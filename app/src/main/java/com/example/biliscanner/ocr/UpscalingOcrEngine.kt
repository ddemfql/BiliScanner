package com.example.biliscanner.ocr

import android.graphics.Bitmap
import com.example.biliscanner.data.Point
import com.example.biliscanner.data.TextBlock

/**
 * 包一层放大识别：把图片按scaleFactor放大后再交给delegate识别，识别结果坐标按1/scaleFactor
 * 缩回原图坐标系。
 *
 * 动机：TiledOcrEngine切条解决的是"整图压缩到ML Kit内部工作分辨率时变糊"，但如果原始截图里
 * logo/UP主标记这类小字本身像素高度就很低（十几像素），不压缩也依然认不出来——这时需要用
 * 插值放大来换取更多可辨认的像素，与切条互补，可以叠加使用。
 */
class UpscalingOcrEngine(
    private val delegate: OcrEngine,
    private val scaleFactor: Double = 2.0
) : OcrEngine {

    init {
        require(scaleFactor > 0.0) { "scaleFactor必须大于0" }
    }

    override fun recognize(bitmap: Bitmap): List<TextBlock> {
        if (scaleFactor == 1.0) {
            return delegate.recognize(bitmap)
        }

        val scaledWidth = (bitmap.width * scaleFactor).toInt().coerceAtLeast(1)
        val scaledHeight = (bitmap.height * scaleFactor).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true)

        val blocks = delegate.recognize(scaled)
        return blocks.map { unscale(it) }
    }

    private fun unscale(block: TextBlock): TextBlock {
        return block.copy(
            box = block.box.map { Point(it.x / scaleFactor, it.y / scaleFactor) },
            x1 = block.x1 / scaleFactor,
            x2 = block.x2 / scaleFactor,
            y1 = block.y1 / scaleFactor,
            y2 = block.y2 / scaleFactor,
            centerX = block.centerX / scaleFactor,
            centerY = block.centerY / scaleFactor,
            width = block.width / scaleFactor,
            height = block.height / scaleFactor
        )
    }

    override fun close() {
        delegate.close()
    }
}
