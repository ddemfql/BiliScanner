package com.example.biliscanner.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BvidUrlDetectorTest {

    @Test
    fun detect_findsBvidInSingleLine() {
        val result = BvidUrlDetector.detect(listOf("看看这个 BV1xx411c7mD 挺好玩"))

        assertEquals(listOf(BvidUrlDetector.Detection.Bvid("BV1xx411c7mD")), result)
    }

    @Test
    fun detect_findsAvNumber() {
        val result = BvidUrlDetector.detect(listOf("av170001 这个视频"))

        assertEquals(listOf(BvidUrlDetector.Detection.Aid(170001L)), result)
    }

    @Test
    fun detect_findsShortLink() {
        val result = BvidUrlDetector.detect(listOf("分享: b23.tv/abc123"))

        assertEquals(listOf(BvidUrlDetector.Detection.ShortLink("https://b23.tv/abc123")), result)
    }

    @Test
    fun detect_findsUrlSplitAcrossTwoLines_viaJoinedHaystack() {
        // OCR把一条URL拆到相邻两行：单独看每一行都不构成完整BV号
        val result = BvidUrlDetector.detect(listOf("视频地址 b23.tv/", "abc123"))

        assertTrue(result.contains(BvidUrlDetector.Detection.ShortLink("https://b23.tv/abc123")))
    }

    @Test
    fun detect_noMatch_returnsEmpty() {
        val result = BvidUrlDetector.detect(listOf("普通聊天内容，没有链接"))

        assertTrue(result.isEmpty())
    }

    @Test
    fun detect_deduplicatesAcrossHaystacks() {
        // 同一个BV号在"逐行拼空格"和"逐行拼接"两种haystack里都会命中一次，需要去重
        val result = BvidUrlDetector.detect(listOf("BV1xx411c7mD"))

        assertEquals(1, result.size)
    }
}
