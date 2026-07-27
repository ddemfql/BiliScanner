package com.example.biliscanner.calibration

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.biliscanner.data.TextBlock
import com.example.biliscanner.ocr.MlKitOcrEngine
import com.example.biliscanner.ocr.OcrEngine
import com.example.biliscanner.ocr.TiledOcrEngine
import com.example.biliscanner.parser.LogoDetector
import com.example.biliscanner.platform.Platform
import com.example.biliscanner.ui.theme.BiliScannerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 让用户对着一张自己手机上的例图，拖两条线对齐某张完整B站卡片的视觉上下边界，
 * 校准出"logo到卡片另一边界"的固定像素高度，取代LayoutParser里内容启发式的猜测。
 * LayoutParser只用centerY切分，因此只需校准一个高度值，不需要完整矩形框选。
 */
class CalibrationActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PLATFORM = "extra_platform"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val platform = Platform.valueOf(
            intent.getStringExtra(EXTRA_PLATFORM) ?: Platform.QQ.name
        )
        setContent {
            BiliScannerTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    CalibrationScreen(
                        platform = platform,
                        modifier = Modifier.padding(innerPadding),
                        onDone = { finish() }
                    )
                }
            }
        }
    }
}

@Composable
private fun CalibrationScreen(platform: Platform, modifier: Modifier = Modifier, onDone: () -> Unit) {
    val context = LocalContext.current
    val calibrationStore = remember { CalibrationStore(context) }
    val ocrEngine = remember { TiledOcrEngine(MlKitOcrEngine(), stripHeight = 500, overlapPx = 150) }
    val scope = rememberCoroutineScope()

    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var topFraction by remember { mutableStateOf(0.25f) }
    var bottomFraction by remember { mutableStateOf(0.75f) }
    var errorText by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }

    val pickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            }
            if (decoded != null) {
                bitmap = decoded
                topFraction = 0.25f
                bottomFraction = 0.75f
                errorText = ""
            }
        }
    }

    val platformLabel = if (platform == Platform.QQ) "QQ" else "微信"

    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Text("校准${platformLabel}卡片区域", style = MaterialTheme.typography.titleLarge)
        Text(
            "选一张包含完整B站卡片的${platformLabel}截图，拖动两条红线对齐卡片的上下边界后点确认",
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
        )

        Button(onClick = {
            pickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }) {
            Text("选择例图")
        }

        val currentBitmap = bitmap
        if (currentBitmap != null) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 12.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                val density = LocalDensity.current
                val displayWidthPx = with(density) { maxWidth.toPx() }
                val scale = displayWidthPx / currentBitmap.width
                val displayHeightPx = currentBitmap.height * scale
                val displayHeightDp = with(density) { displayHeightPx.toDp() }

                Image(
                    bitmap = currentBitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.width(maxWidth).height(displayHeightDp)
                )

                CalibrationLine(
                    label = "卡片上边界",
                    fraction = topFraction,
                    containerHeightPx = displayHeightPx,
                    onFractionChange = { topFraction = it }
                )
                CalibrationLine(
                    label = "卡片下边界",
                    fraction = bottomFraction,
                    containerHeightPx = displayHeightPx,
                    onFractionChange = { bottomFraction = it }
                )
            }

            Button(
                enabled = !isProcessing,
                modifier = Modifier.padding(top = 12.dp),
                onClick = {
                    isProcessing = true
                    errorText = ""
                    val loFraction = minOf(topFraction, bottomFraction)
                    val hiFraction = maxOf(topFraction, bottomFraction)
                    scope.launch {
                        val height = withContext(Dispatchers.IO) {
                            calibrateHeight(ocrEngine, currentBitmap, loFraction, hiFraction, platform)
                        }
                        isProcessing = false
                        if (height != null && height > 0f) {
                            if (platform == Platform.QQ) {
                                calibrationStore.saveQqHeight(height)
                            } else {
                                calibrationStore.saveWechatHeight(height)
                            }
                            Toast.makeText(context, "校准成功", Toast.LENGTH_SHORT).show()
                            onDone()
                        } else {
                            errorText = "请确保框选范围内只有一个完整卡片的哔哩哔哩logo，重新调整后再试"
                        }
                    }
                }
            ) {
                Text(if (isProcessing) "识别中…" else "确认")
            }
        }

        if (errorText.isNotEmpty()) {
            Text(
                errorText,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun CalibrationLine(
    label: String,
    fraction: Float,
    containerHeightPx: Float,
    onFractionChange: (Float) -> Unit
) {
    val density = LocalDensity.current
    val latestFraction = rememberUpdatedState(fraction)
    val yDp = with(density) { (fraction * containerHeightPx).toDp() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .offset(y = yDp)
            .height(2.dp)
            .background(Color.Red)
            .pointerInput(containerHeightPx) {
                detectVerticalDragGestures { _, dragAmount ->
                    val newFraction = (latestFraction.value * containerHeightPx + dragAmount) / containerHeightPx
                    onFractionChange(newFraction.coerceIn(0f, 1f))
                }
            }
    )
    Text(
        label,
        color = Color.Red,
        fontSize = 11.sp,
        modifier = Modifier.offset(y = yDp - 14.dp)
    )
}

/**
 * 在用户框选的[loFraction,hiFraction]区间内找唯一的logo文字块，
 * 按平台算出"logo到卡片另一边界"的高度：QQ的logo在卡片顶部，微信的logo在卡片底部。
 */
private fun calibrateHeight(
    ocrEngine: OcrEngine,
    bitmap: Bitmap,
    loFraction: Float,
    hiFraction: Float,
    platform: Platform
): Float? {
    val lo = loFraction * bitmap.height
    val hi = hiFraction * bitmap.height

    val blocks: List<TextBlock> = ocrEngine.recognize(bitmap)
    val logos = blocks.filter { it.centerY in lo.toDouble()..hi.toDouble() && LogoDetector.isLogo(it.text) }
    val logo = logos.singleOrNull() ?: return null

    return if (platform == Platform.QQ) {
        (hi - logo.centerY).toFloat()
    } else {
        (logo.centerY - lo).toFloat()
    }
}
