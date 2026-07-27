package com.example.biliscanner.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import com.example.biliscanner.R
import com.example.biliscanner.data.CardMatch
import kotlin.math.abs

/**
 * 管理悬浮球与结果小长条，纯View+WindowManager操作，不依赖Activity生命周期。
 * 悬浮球和每条结果长条各自是独立的overlay window。
 */
class OverlayController(
    private val context: Context,
    private val onBallClick: () -> Unit,
    private val onResultClick: (CardMatch) -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val inflater = LayoutInflater.from(context)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    private var ballView: View? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var ballSizePx: Int = 0
    private val stripViews = mutableListOf<View>()
    private val clearEmptyHintRunnable = Runnable { clearResults() }

    // overlay_ball.xml设计时以56dp为基准（默认文字14sp），球尺寸变化时文字按同比例缩放。
    private companion object {
        const val BASE_BALL_SIZE_DP = 56
        const val BASE_BALL_TEXT_SP = 14f
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachBall(sizeDp: Int) {
        if (ballView != null) return

        val density = context.resources.displayMetrics.density
        val sizePx = (sizeDp * density).toInt()

        val view = inflater.inflate(R.layout.overlay_ball, null)
        view.layoutParams = ViewGroup.LayoutParams(sizePx, sizePx)
        view.findViewById<TextView>(R.id.overlay_ball_text).textSize =
            BASE_BALL_TEXT_SP * sizeDp / BASE_BALL_SIZE_DP

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 300
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                    }
                    params.x = startX + dx.toInt()
                    params.y = startY + dy.toInt()
                    windowManager.updateViewLayout(v, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        v.performClick()
                        onBallClick()
                    } else {
                        snapToEdge(v, params)
                    }
                    true
                }
                else -> false
            }
        }
        view.setOnClickListener { }

        windowManager.addView(view, params)
        ballView = view
        ballParams = params
        ballSizePx = sizePx
    }

    /**
     * 截图前把悬浮球隐藏——MediaProjection镶镜的是整块物理屏幕，悬浮球和结果长条
     * 这类自身overlay window也会被拍进去，OCR会把球上的"识别"字样、条上的"未搜索到结果"
     * 等文案当成聊天截图内容，污染卡片切分和标题解析。此处只隐藏球本身，
     * 结果长条由clearResults()负责清（调用方点击时会先clearResults再截图）。
     */
    fun hideBall() {
        ballView?.visibility = View.INVISIBLE
    }

    fun showBall() {
        ballView?.visibility = View.VISIBLE
    }

    private fun snapToEdge(view: View, params: WindowManager.LayoutParams) {
        val displayMetrics = context.resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val ballWidth = view.width.takeIf { it > 0 } ?: ballSizePx
        params.x = if (params.x + ballWidth / 2 < screenWidth / 2) 0 else screenWidth - ballWidth
        windowManager.updateViewLayout(view, params)
    }

    fun showResults(matches: List<CardMatch>) {
        clearResults()

        if (matches.isEmpty()) {
            showEmptyHint()
            return
        }

        val ballBottom = (ballParams?.y ?: 300) + ballSizePx
        matches.forEachIndexed { index, match ->
            val stripView = inflater.inflate(R.layout.overlay_result_strip, null)
            val best = match.results.firstOrNull()

            stripView.findViewById<TextView>(R.id.strip_title).text = match.card.title.ifBlank { "(无标题)" }
            stripView.findViewById<TextView>(R.id.strip_up).text = "UP: ${match.card.up}"
            stripView.findViewById<TextView>(R.id.strip_score).text = if (best != null) {
                "[${best.score?.toInt() ?: 0}分] ${best.bvid}"
            } else {
                "未搜索到结果"
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = ballBottom + index * 110
            }

            stripView.setOnClickListener {
                clearResults()
                onResultClick(match)
            }

            windowManager.addView(stripView, params)
            stripViews.add(stripView)
        }
    }

    private fun showEmptyHint() {
        val stripView = TextView(context).apply {
            text = context.getString(R.string.toast_no_card_detected)
            setBackgroundResource(R.drawable.bg_overlay_strip)
            setTextColor(0xFF000000.toInt())
            setPadding(24, 16, 24, 16)
        }

        val ballBottom = (ballParams?.y ?: 300) + ballSizePx
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = ballBottom
        }

        windowManager.addView(stripView, params)
        stripViews.add(stripView)
        mainHandler.postDelayed(clearEmptyHintRunnable, 3000)
    }

    fun clearResults() {
        mainHandler.removeCallbacks(clearEmptyHintRunnable)
        stripViews.forEach { view ->
            runCatching { windowManager.removeView(view) }
        }
        stripViews.clear()
    }

    fun detach() {
        clearResults()
        ballView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        ballView = null
        ballParams = null
    }
}
