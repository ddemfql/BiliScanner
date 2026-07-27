package com.example.biliscanner.ocr

import android.graphics.Bitmap
import com.example.biliscanner.data.Point
import com.example.biliscanner.data.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 验证UpscalingOcrEngine的放大/坐标换算逻辑，不接真实ML Kit，
 * 用FakeOcrEngine模拟delegate按输入bitmap尺寸返回不同的识别结果。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpscalingOcrEngineTest {

    private fun block(text: String, centerX: Double, centerY: Double, w: Double = 100.0, h: Double = 40.0): TextBlock {
        val x1 = centerX - w / 2
        val x2 = centerX + w / 2
        val y1 = centerY - h / 2
        val y2 = centerY + h / 2
        return TextBlock(
            text = text,
            box = listOf(Point(x1, y1), Point(x2, y1), Point(x2, y2), Point(x1, y2)),
            score = 1.0,
            x1 = x1,
            x2 = x2,
            y1 = y1,
            y2 = y2,
            centerX = centerX,
            centerY = centerY,
            width = w,
            height = h
        )
    }

    private class FakeOcrEngine(
        private val responsesBySize: Map<Pair<Int, Int>, List<TextBlock>>
    ) : OcrEngine {
        val calledSizes = mutableListOf<Pair<Int, Int>>()

        override fun recognize(bitmap: Bitmap): List<TextBlock> {
            val size = bitmap.width to bitmap.height
            calledSizes.add(size)
            return responsesBySize[size] ?: emptyList()
        }

        override fun close() {}
    }

    @Test
    fun `按scaleFactor放大后交给delegate识别`() {
        val bitmap = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        val fake = FakeOcrEngine(mapOf((400 to 600) to emptyList()))
        val engine = UpscalingOcrEngine(fake, scaleFactor = 2.0)

        engine.recognize(bitmap)

        assertEquals(1, fake.calledSizes.size)
        assertEquals(400 to 600, fake.calledSizes[0])
    }

    @Test
    fun `识别结果坐标按1除scaleFactor缩回原图坐标系`() {
        val bitmap = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        // 放大后的图里，文字中心在(400,300)，尺寸200x80
        val scaledBlock = block("hello", centerX = 400.0, centerY = 300.0, w = 200.0, h = 80.0)
        val fake = FakeOcrEngine(mapOf((400 to 600) to listOf(scaledBlock)))
        val engine = UpscalingOcrEngine(fake, scaleFactor = 2.0)

        val result = engine.recognize(bitmap)

        assertEquals(1, result.size)
        val r = result[0]
        assertEquals("hello", r.text)
        assertEquals(200.0, r.centerX, 0.001)
        assertEquals(150.0, r.centerY, 0.001)
        assertEquals(100.0, r.width, 0.001)
        assertEquals(40.0, r.height, 0.001)
        assertEquals(150.0, r.x1, 0.001)
        assertEquals(250.0, r.x2, 0.001)
        assertEquals(130.0, r.y1, 0.001)
        assertEquals(170.0, r.y2, 0.001)
        // box角点也应按同样比例缩回
        assertEquals(150.0, r.box[0].x, 0.001)
        assertEquals(130.0, r.box[0].y, 0.001)
    }

    @Test
    fun `scaleFactor等于1时直接委托不做多余的位图重建`() {
        val bitmap = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        val expected = listOf(block("passthrough", centerX = 100.0, centerY = 150.0))
        val fake = FakeOcrEngine(mapOf((200 to 300) to expected))
        val engine = UpscalingOcrEngine(fake, scaleFactor = 1.0)

        val result = engine.recognize(bitmap)

        assertEquals(expected, result)
    }

    @Test
    fun `scaleFactor必须大于0`() {
        var threw = false
        try {
            UpscalingOcrEngine(FakeOcrEngine(emptyMap()), scaleFactor = 0.0)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun `close委托给delegate`() {
        var closed = false
        val fake = object : OcrEngine {
            override fun recognize(bitmap: Bitmap): List<TextBlock> = emptyList()
            override fun close() {
                closed = true
            }
        }
        UpscalingOcrEngine(fake).close()
        assertTrue(closed)
    }
}
