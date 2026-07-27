package com.example.biliscanner.ocr

import android.graphics.Bitmap
import com.example.biliscanner.data.Point
import com.example.biliscanner.data.TextBlock
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions

/**
 * 对应 bilibili/ocr/parser.py 中 self.ocr = PaddleOCR(...) 及 recognize() 的识别部分。
 *
 * PaddleOCR 在移动端没有轻量可用方案，改用 ML Kit 中文文字识别（设备端离线运行）。
 * ML Kit 不提供可用的行级置信度（Text.Line/Text.Element 的 confidence 长期返回 null），
 * 故 score 固定为 1.0，不复现 Python 端 score < 0.5 的过滤逻辑。
 */
class MlKitOcrEngine : OcrEngine {

    private val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())

    /**
     * 对应 OCRParser.recognize(image)。
     * ML Kit的Task为异步API，用 Tasks.await 阻塞等待，调用方需在后台线程调用。
     */
    override fun recognize(bitmap: Bitmap): List<TextBlock> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = Tasks.await(recognizer.process(image))

        val blocks = mutableListOf<TextBlock>()

        for (textBlock in result.textBlocks) {
            for (line in textBlock.lines) {
                val box = lineBox(line) ?: continue

                val xs = box.map { it.x }
                val ys = box.map { it.y }
                val x1 = xs.min()
                val x2 = xs.max()
                val y1 = ys.min()
                val y2 = ys.max()

                blocks.add(
                    TextBlock(
                        text = line.text,
                        box = box,
                        score = 1.0,
                        x1 = x1,
                        x2 = x2,
                        y1 = y1,
                        y2 = y2,
                        centerX = (x1 + x2) / 2,
                        centerY = (y1 + y2) / 2,
                        width = x2 - x1,
                        height = y2 - y1
                    )
                )
            }
        }

        return blocks
    }

    /**
     * 对应 Python box 字段：4个角点坐标。
     * cornerPoints 缺失时退化用 boundingBox 的四角。
     */
    private fun lineBox(line: com.google.mlkit.vision.text.Text.Line): List<Point>? {
        val corners = line.cornerPoints
        if (corners != null && corners.size == 4) {
            return corners.map { Point(it.x.toDouble(), it.y.toDouble()) }
        }

        val rect = line.boundingBox ?: return null
        return listOf(
            Point(rect.left.toDouble(), rect.top.toDouble()),
            Point(rect.right.toDouble(), rect.top.toDouble()),
            Point(rect.right.toDouble(), rect.bottom.toDouble()),
            Point(rect.left.toDouble(), rect.bottom.toDouble())
        )
    }

    override fun close() {
        recognizer.close()
    }
}
