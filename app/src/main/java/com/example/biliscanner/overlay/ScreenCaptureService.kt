package com.example.biliscanner.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.graphics.PixelFormat
import android.view.WindowManager
import android.widget.Toast
import com.example.biliscanner.R
import com.example.biliscanner.calibration.CalibrationStore
import com.example.biliscanner.data.CardMatch
import com.example.biliscanner.ocr.MlKitOcrEngine
import com.example.biliscanner.ocr.OcrParser
import com.example.biliscanner.ocr.TiledOcrEngine
import com.example.biliscanner.data.BilibiliCard
import com.example.biliscanner.data.SearchResult
import com.example.biliscanner.parser.BvidUrlDetector
import com.example.biliscanner.search.BiliSearchClient
import com.example.biliscanner.search.FuzzyMatcher
import com.example.biliscanner.search.VideoUrlResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.io.File
import java.io.FileOutputStream

/**
 * 前台服务：持有MediaProjection，创建一次性的VirtualDisplay+ImageReader持续接收最新帧。
 * 悬浮球点击时取缓存的最新帧跑OCR->卡片解析->B站搜索->悬浮长条展示。
 */
class ScreenCaptureService : Service() {

    companion object {
        const val ACTION_START = "com.example.biliscanner.action.START_CAPTURE"
        const val ACTION_STOP = "com.example.biliscanner.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val NOTIFICATION_CHANNEL_ID = "screen_capture_channel"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "BiliScanner"
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val captureThread = HandlerThread("BiliScannerCapture").apply { start() }
    private val captureHandler = Handler(captureThread.looper)

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureWidth = 0
    private var captureHeight = 0
    private var captureDensityDpi = 0

    private var overlayController: OverlayController? = null
    private val ocrEngine by lazy { TiledOcrEngine(MlKitOcrEngine(), stripHeight = 500, overlapPx = 150) }
    private val ocrParser by lazy { OcrParser(ocrEngine, CalibrationStore(applicationContext)) }
    private val searchClient by lazy { BiliSearchClient() }
    private val urlResolver by lazy { VideoUrlResolver() }

    private val mediaProjectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                startForegroundNotification()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val resultData = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
                if (resultData == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startCapture(resultCode, resultData)
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundNotification() {
        val channelManager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        channelManager.createNotificationChannel(channel)

        val stopIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE
        )

        val notification = Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setSmallIcon(R.mipmap.ic_launcher)
            .addAction(0, getString(R.string.notification_action_stop), stopPendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startCapture(resultCode: Int, resultData: Intent) {
        val projectionManager = getSystemService(MediaProjectionManager::class.java)
        val projection = requireNotNull(projectionManager.getMediaProjection(resultCode, resultData))
        mediaProjection = projection
        projection.registerCallback(mediaProjectionCallback, mainHandler)

        val windowManager = getSystemService(WindowManager::class.java)
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi
        captureWidth = width
        captureHeight = height
        captureDensityDpi = density

        overlayController = OverlayController(
            context = this,
            onBallClick = { onBallClicked() },
            onResultClick = { match -> onResultClicked(match) }
        ).also { it.attachBall(OverlaySettingsStore(applicationContext).getBallSizeDp()) }
    }

    /**
     * VirtualDisplay(AUTO_MIRROR)只在物理屏幕真正发生"画面损坏"(damage)时才产帧——对着
     * 一张静止的图片截图点击悬浮球，系统可能几十秒都不推新帧（日志显示onImageAvailable
     * 每分钟才触发一次，对应状态栏时钟跳动，而不是点击时刻）。resize()改的是这个镶镜
     * sink自身的尺寸，不会影响物理屏幕是否发生damage，所以无法据此强制拿到新帧。
     * 真正可靠的办法是每次点击都新建一个VirtualDisplay+ImageReader：新建的镶镜sink
     * 首帧会立即拿到当前画面（如同接上一块新显示器），不依赖画面是否有可见变化，
     * 用完立刻释放。Android 14+对同一个MediaProjection token只能createVirtualDisplay
     * 一次，但当前测试机是Android 12，暂不受此限制。
     */
    private suspend fun captureOneFrame(): Bitmap? {
        val projection = mediaProjection ?: return null
        return withTimeoutOrNull(1500L) {
            suspendCancellableCoroutine { cont ->
                val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
                val display: VirtualDisplay? = projection.createVirtualDisplay(
                    "BiliScannerCapture",
                    captureWidth, captureHeight, captureDensityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.surface,
                    null,
                    mainHandler
                )
                if (display == null) {
                    reader.close()
                    cont.resume(null)
                    return@suspendCancellableCoroutine
                }
                virtualDisplay = display
                imageReader = reader

                val torndown = java.util.concurrent.atomic.AtomicBoolean(false)
                fun teardown() {
                    if (!torndown.compareAndSet(false, true)) return
                    display.release()
                    reader.close()
                    if (virtualDisplay === display) virtualDisplay = null
                    if (imageReader === reader) imageReader = null
                }

                reader.setOnImageAvailableListener({ r ->
                    val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                    val bitmap = try {
                        imageToBitmap(image)
                    } finally {
                        image.close()
                    }
                    teardown()
                    if (cont.isActive) cont.resume(bitmap)
                }, captureHandler)

                cont.invokeOnCancellation { teardown() }
            }
        }
    }

    private fun imageToBitmap(image: android.media.Image): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width

        val bitmap = Bitmap.createBitmap(
            image.width + rowPadding / pixelStride,
            image.height,
            Bitmap.Config.ARGB_8888
        )
        bitmap.copyPixelsFromBuffer(buffer)
        return if (rowPadding == 0) {
            bitmap
        } else {
            Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
        }
    }

    /**
     * MediaProjection镶镜的是整块物理屏幕，悬浮球和上一次的结果长条这类本应用自身的
     * overlay window也会被拍进去——OCR会把球上的"识别"字样、条上的"未搜索到结果"等
     * UI文案当成聊天截图内容，污染卡片切分和标题/UP解析（曾多次拿到title/up全空的帧）。
     * 因此点击时先隐藏球+清空结果条，再强制解码下一帧新画面，等到这帧真正到来后才取用。
     */
    private fun onBallClicked() {
        overlayController?.hideBall()
        overlayController?.clearResults()

        serviceScope.launch {
            delay(150L)
            val bitmap = captureOneFrame()

            if (bitmap == null) {
                Log.w(TAG, "onBallClicked: 超时未拿到新截图帧")
                mainHandler.post {
                    Toast.makeText(this@ScreenCaptureService, "还没拿到画面，请稍后再试", Toast.LENGTH_SHORT).show()
                    overlayController?.showBall()
                }
                return@launch
            }
            saveDebugBitmap(bitmap)

            val startedAt = android.os.SystemClock.uptimeMillis()

            val matches = withContext(Dispatchers.IO) {
                val (blocks, cards) = ocrParser.parseWithBlocks(bitmap)
                Log.d(TAG, "OCR解析出 ${cards.size} 个卡片")

                // 截图里直接出现B站视频链接/BV号/av号时（分享的是链接而不是卡片截图），
                // 不必再走标题/UP模糊搜索——直接用链接本身查视频详情，跳过所有猜测。
                val urlDetections = BvidUrlDetector.detect(blocks.map { it.text })
                if (urlDetections.isNotEmpty()) {
                    Log.d(TAG, "识别到视频链接: $urlDetections")
                    return@withContext urlDetections
                        .mapNotNull { detection -> urlResolver.resolve(detection) }
                        .distinct()
                        .mapNotNull { bvid -> urlResolver.fetchVideoInfo(bvid) }
                        .map { info -> CardMatch(BilibiliCard(title = info.title, up = info.author), listOf(info)) }
                }

                cards.map { card -> buildCardMatch(card) }
            }
            Log.d(TAG, "识别+搜索共耗时 ${android.os.SystemClock.uptimeMillis() - startedAt}ms，卡片数=${matches.size}")

            mainHandler.post {
                overlayController?.showBall()
                overlayController?.showResults(matches)
            }
        }
    }

    /**
     * up/title拼成一个字符串整体搜索时，只要其中一侧被OCR分行污染，脏字符串就会拉低
     * 真正视频在B站搜索结果里的相关性排名，很容易连候选池都进不去——这是接口层面的
     * 问题，排序算法补不回来。改为up、title分别单独发一次搜索，按bvid合并去重成一个
     * 候选池，再用FuzzyMatcher统一排序：只要两次搜索中有一侧关键词是干净的，对应候选
     * 就能进池子，不依赖另一侧脏文本。
     *
     * title搜索前先跳过"疑似聊天昵称前缀"：QQ/微信卡片标题前面偶尔会连着发送者/群昵称
     * 的残留文字，跳过直到title里出现up名称片段为止（找不到则不跳，原样搜）。
     * 若跳过后的title搜索没有结果，再退回"title去掉up名称"搜一次——这种情况通常是
     * up名称本身混进了标题文字里，把它去掉能让关键词更干净。两次都失败就放弹，不再
     * 额外发起滑窗等更多请求，控制耗时。
     */
    private suspend fun buildCardMatch(card: BilibiliCard): CardMatch = coroutineScope {
        val upResults = if (card.up.isNotBlank()) {
            async { searchClient.search(card.up) }
        } else null

        val strippedTitle = stripLeadingNoiseBeforeUpName(card.title, card.up)
        var titleResults = if (strippedTitle.isNotBlank()) {
            searchClient.search(strippedTitle)
        } else emptyList()

        if (titleResults.isEmpty() && card.up.isNotBlank() && strippedTitle.contains(card.up)) {
            val withoutUpName = strippedTitle.replace(card.up, "").trim()
            if (withoutUpName.isNotBlank()) {
                titleResults = searchClient.search(withoutUpName)
            }
        }

        val rawResults = ((upResults?.await() ?: emptyList()) + titleResults)
            .distinctBy { it.bvid }

        Log.d(TAG, "卡片 title=\"${card.title}\" up=\"${card.up}\" 合并候选 ${rawResults.size} 条：" +
            rawResults.joinToString(" | ") { "${it.title}/${it.author}" })

        val results = FuzzyMatcher.rank(rawResults, titleKeyword = card.title, authorKeyword = card.up)
        Log.d(TAG, "排出 ${results.size} 条，最佳=${results.firstOrNull()?.let { "${it.title}/${it.bvid} score=${it.score}" }}")

        CardMatch(card, results)
    }

    /**
     * 跳过title开头直到up名称片段出现为止（找不到就不跳，原样返回）。
     * 没有名字词典无法可靠判断"像不像人名"，所以不猜测跳过几个字，
     * 而是用已经解析出来的up名称本身当锚点——它就是最可靠的"人名"样本。
     */
    private fun stripLeadingNoiseBeforeUpName(title: String, up: String): String {
        if (up.isBlank()) return title
        val idx = title.indexOf(up)
        return if (idx > 0) title.substring(idx) else title
    }

    /**
     * 排查"识别不到卡片"时用：把当次悬浮球点击实际拿到的截图存到应用私有目录，
     * 用 adb pull 取出即可确认VirtualDisplay捕获的画面是否正常、是否包含预期卡片。
     */
    private fun saveDebugBitmap(bitmap: Bitmap) {
        try {
            val file = File(getExternalFilesDir(null), "last_capture.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            Log.d(TAG, "已保存调试截图: ${file.absolutePath}")
        } catch (e: Exception) {
            Log.w(TAG, "保存调试截图失败", e)
        }
    }

    private fun onResultClicked(match: CardMatch) {
        val bvid = match.results.firstOrNull()?.bvid
        if (!bvid.isNullOrBlank()) {
            BilibiliLauncher.launch(this, bvid)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        overlayController?.detach()
        overlayController = null
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.unregisterCallback(mediaProjectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
        ocrEngine.close()
        captureThread.quitSafely()
    }
}
