package com.example.biliscanner.parser

import android.graphics.Bitmap
import android.graphics.Color
import com.example.biliscanner.data.Point
import com.example.biliscanner.data.TextBlock
import com.example.biliscanner.platform.Platform
import com.example.biliscanner.platform.PlatformDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 完整链路测试：TextBlock(模拟OCR) -> PlatformDetector -> LayoutParser -> BilibiliCardParser。
 * 不接OCR。LayoutParser.splitWechat依赖Bitmap.getPixel做背景采样，
 * 用Robolectric在JVM上模拟Bitmap，聊天区域填充RGB(237,237,237)，卡片区域填充RGB(255,255,255)。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LayoutParserTest {

    private val platformDetector = PlatformDetector()
    private val layoutParser = LayoutParser()
    private val cardParser = BilibiliCardParser()

    private val chatBg = Color.rgb(237, 237, 237)
    private val cardBg = Color.rgb(255, 255, 255)

    private val dummyBitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)

    /**
     * 构造一个模拟OCR识别出的TextBlock。box坐标与x1/x2/y1/y2/center保持一致。
     */
    private fun block(text: String, x1: Double, y1: Double, x2: Double, y2: Double): TextBlock {
        return TextBlock(
            text = text,
            box = listOf(
                Point(x1, y1),
                Point(x2, y1),
                Point(x2, y2),
                Point(x1, y2)
            ),
            score = 0.99,
            x1 = x1,
            x2 = x2,
            y1 = y1,
            y2 = y2,
            centerX = (x1 + x2) / 2,
            centerY = (y1 + y2) / 2,
            width = x2 - x1,
            height = y2 - y1
        )
    }

    @Test
    fun splitCards_usesFanCountAnchorWhenNoLogoOrPlayCount() {
        val blocks = listOf(
            block("UP主:某人", 0.0, 200.0, 300.0, 230.0),
            block("9.9万粉丝", 0.0, 260.0, 300.0, 290.0),
            block("QQ小程序", 0.0, 400.0, 300.0, 430.0)
        )

        val cards = layoutParser.splitCards(dummyBitmap, blocks, Platform.QQ)

        assertEquals(1, cards.size)
        assertTrue(cards[0].any { it.text.contains("粉丝") })
    }

    @Test
    fun splitCards_prefersLogoOverFanCountAnchor() {
        val blocks = listOf(
            block("哔哩哔哩", 0.0, 100.0, 300.0, 130.0),
            block("9.9万粉丝", 0.0, 260.0, 300.0, 290.0),
            block("QQ小程序", 0.0, 400.0, 300.0, 430.0)
        )

        val cards = layoutParser.splitCards(dummyBitmap, blocks, Platform.QQ)

        assertEquals(1, cards.size)
        assertTrue(cards[0].any { it.text.contains("哔哩哔哩") })
    }

    @Test
    fun splitCards_prefersPlayCountOverFanCountAnchor() {
        val blocks = listOf(
            block("播放:53.2万", 0.0, 100.0, 300.0, 130.0),
            block("9.9万粉丝", 0.0, 260.0, 300.0, 290.0),
            block("QQ小程序", 0.0, 400.0, 300.0, 430.0)
        )

        val cards = layoutParser.splitCards(dummyBitmap, blocks, Platform.QQ)

        assertEquals(1, cards.size)
        assertTrue(cards[0].any { it.text.contains("播放") })
    }

    @Test
    fun splitCards_returnsEmptyWhenNoAnchorAtAll() {
        val blocks = listOf(
            block("随便的聊天内容", 0.0, 100.0, 300.0, 130.0),
            block("QQ小程序", 0.0, 400.0, 300.0, 430.0)
        )

        val cards = layoutParser.splitCards(dummyBitmap, blocks, Platform.QQ)

        assertTrue(cards.isEmpty())
    }
}
