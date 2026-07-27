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
 * 验证TiledOcrEngine的切条/坐标换算/重叠去重逻辑，不接真实ML Kit，
 * 用FakeOcrEngine模拟delegate按输入条高度返回不同的识别结果。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TiledOcrEngineTest {

    private fun block(text: String, centerY: Double, height: Double = 40.0): TextBlock {
        val y1 = centerY - height / 2
        val y2 = centerY + height / 2
        return TextBlock(
            text = text,
            box = listOf(Point(0.0, y1), Point(100.0, y1), Point(100.0, y2), Point(0.0, y2)),
            score = 1.0,
            x1 = 0.0,
            x2 = 100.0,
            y1 = y1,
            y2 = y2,
            centerX = 50.0,
            centerY = centerY,
            width = 100.0,
            height = height
        )
    }

    private class FakeOcrEngine(
        private val responsesByStripHeight: Map<Int, List<TextBlock>>
    ) : OcrEngine {
        val calledHeights = mutableListOf<Int>()

        override fun recognize(bitmap: Bitmap): List<TextBlock> {
            calledHeights.add(bitmap.height)
            return responsesByStripHeight[bitmap.height] ?: emptyList()
        }

        override fun close() {}
    }

    @Test
    fun `矮图直接委托给delegate，不切条`() {
        val bitmap = Bitmap.createBitmap(200, 500, Bitmap.Config.ARGB_8888)
        val expected = listOf(block("hello", 250.0))
        val fake = FakeOcrEngine(mapOf(500 to expected))
        val engine = TiledOcrEngine(fake, stripHeight = 900, overlapPx = 250)

        val result = engine.recognize(bitmap)

        assertEquals(1, fake.calledHeights.size)
        assertEquals(500, fake.calledHeights[0])
        assertEquals(expected, result)
    }

    @Test
    fun `高图按条切分并把坐标换算回整图`() {
        // stripHeight=1000, overlapPx=200 => stride=800
        // 总高1500: 条1 top=0 height=1000覆盖[0,1000)；条2 top=800 height=700覆盖[800,1500)
        val totalHeight = 1500
        val bitmap = Bitmap.createBitmap(200, totalHeight, Bitmap.Config.ARGB_8888)

        // 条2里局部y=600 对应整图y=800+600=1400，不在重叠区，应原样换算
        val uniqueBlock = block("unique", centerY = 600.0)

        val fake = FakeOcrEngine(
            mapOf(
                1000 to emptyList(),
                700 to listOf(uniqueBlock)
            )
        )
        val engine = TiledOcrEngine(fake, stripHeight = 1000, overlapPx = 200)

        val result = engine.recognize(bitmap)

        assertEquals(2, fake.calledHeights.size)
        assertEquals(listOf(1000, 700), fake.calledHeights)
        assertEquals(1, result.size)
        assertEquals("unique", result[0].text)
        assertEquals(1400.0, result[0].centerY, 0.001)
    }

    @Test
    fun `重叠区域同一行取margin更大的一份，丢弃另一份`() {
        // stripHeight=1000, overlapPx=200 => stride=800
        // 条1覆盖[0,1000)，条2覆盖[800,1500)，重叠区间为整图[800,1000)
        val totalHeight = 1500
        val bitmap = Bitmap.createBitmap(200, totalHeight, Bitmap.Config.ARGB_8888)

        // 目标整图绝对位置y=850：
        // 条1(top=0)里局部y=850，margin=min(850,1000-850)=150（离条1中心更近）
        // 条2(top=800)里局部y=50，margin=min(50,700-50)=50（贴近条2上边缘，更不可信）
        val fromStrip1 = block("A_near_center", centerY = 850.0)
        val fromStrip2 = block("B_near_edge", centerY = 50.0)

        val fake = FakeOcrEngine(
            mapOf(
                1000 to listOf(fromStrip1),
                700 to listOf(fromStrip2)
            )
        )
        val engine = TiledOcrEngine(fake, stripHeight = 1000, overlapPx = 200)

        val result = engine.recognize(bitmap)

        assertEquals(1, result.size)
        assertEquals("A_near_center", result[0].text)
        assertEquals(850.0, result[0].centerY, 0.001)
    }

    @Test
    fun `不重叠的多行都应保留`() {
        val totalHeight = 1500
        val bitmap = Bitmap.createBitmap(200, totalHeight, Bitmap.Config.ARGB_8888)

        val inStrip1 = block("top_line", centerY = 100.0)
        val inStrip2 = block("bottom_line", centerY = 600.0)

        val fake = FakeOcrEngine(
            mapOf(
                1000 to listOf(inStrip1),
                700 to listOf(inStrip2)
            )
        )
        val engine = TiledOcrEngine(fake, stripHeight = 1000, overlapPx = 200)

        val result = engine.recognize(bitmap).sortedBy { it.centerY }

        assertEquals(2, result.size)
        assertEquals("top_line", result[0].text)
        assertEquals(100.0, result[0].centerY, 0.001)
        assertEquals("bottom_line", result[1].text)
        assertEquals(1400.0, result[1].centerY, 0.001)
    }

    @Test
    fun `stripHeight必须大于overlapPx`() {
        var threw = false
        try {
            TiledOcrEngine(FakeOcrEngine(emptyMap()), stripHeight = 200, overlapPx = 200)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }
}
