package com.example.biliscanner.ocr

import android.graphics.Bitmap
import com.example.biliscanner.data.Point
import com.example.biliscanner.data.TextBlock

/**
 * 包一层分块识别：把高截图切成若干条有重叠的横条分别识别，再把坐标换算回整图坐标，
 * 按几何重叠去重合并。
 *
 * 动机：ML Kit检测阶段要把整张截图压缩到内部固定工作分辨率再找文字框，
 * logo/UP主图标这类本来就小的文字在整图压缩后可能被压没（完全漏检）或识别成错字。
 * 分块后每一条本身尺寸小，进入检测阶段几乎不需要压缩，小字能保留更多细节。
 */
class TiledOcrEngine(
    private val delegate: OcrEngine,
    private val stripHeight: Int = 900,
    private val overlapPx: Int = 250
) : OcrEngine {

    init {
        require(stripHeight > overlapPx) { "stripHeight必须大于overlapPx，否则条间步进<=0" }
    }

    override fun recognize(bitmap: Bitmap): List<TextBlock> {
        val height = bitmap.height
        if (height <= stripHeight) {
            return delegate.recognize(bitmap)
        }

        val stride = stripHeight - overlapPx
        val candidates = mutableListOf<Pair<TextBlock, Double>>()

        var top = 0
        while (true) {
            val bottom = minOf(height, top + stripHeight)
            val stripH = bottom - top
            if (stripH <= 0) break

            val strip = Bitmap.createBitmap(bitmap, 0, top, bitmap.width, stripH)
            val blocks = delegate.recognize(strip)

            for (b in blocks) {
                // 到本条上下边缘的最近距离：越靠近条中心，越不容易被裁切边界切断文字，越可信，
                // 用于后续在重叠区域的重复识别结果里选更靠谱的一份。
                val margin = minOf(b.centerY, stripH - b.centerY)
                candidates.add(shift(b, top.toDouble()) to margin)
            }

            if (bottom >= height) break
            top += stride
        }

        return dedupe(candidates)
    }

    private fun shift(block: TextBlock, dy: Double): TextBlock {
        return block.copy(
            box = block.box.map { Point(it.x, it.y + dy) },
            y1 = block.y1 + dy,
            y2 = block.y2 + dy,
            centerY = block.centerY + dy
        )
    }

    /**
     * 重叠区域里同一行文字会被相邻两条各识别一次，按几何重叠（IoU）判定为同一行，
     * 保留margin更大（离裁切边界更远，即更居中）的一份，丢弃另一份。
     */
    private fun dedupe(candidates: List<Pair<TextBlock, Double>>): List<TextBlock> {
        val sorted = candidates.sortedByDescending { it.second }
        val kept = mutableListOf<TextBlock>()

        for ((block, _) in sorted) {
            val overlapsKept = kept.any { iou(it, block) > IOU_MERGE_THRESHOLD }
            if (!overlapsKept) {
                kept.add(block)
            }
        }

        return kept.sortedBy { it.centerY }
    }

    private fun iou(a: TextBlock, b: TextBlock): Double {
        val left = maxOf(a.x1, b.x1)
        val right = minOf(a.x2, b.x2)
        val top = maxOf(a.y1, b.y1)
        val bottom = minOf(a.y2, b.y2)

        if (right <= left || bottom <= top) return 0.0

        val intersection = (right - left) * (bottom - top)
        val areaA = (a.x2 - a.x1) * (a.y2 - a.y1)
        val areaB = (b.x2 - b.x1) * (b.y2 - b.y1)
        val union = areaA + areaB - intersection

        return if (union <= 0.0) 0.0 else intersection / union
    }

    override fun close() {
        delegate.close()
    }

    companion object {
        private const val IOU_MERGE_THRESHOLD = 0.3
    }
}
