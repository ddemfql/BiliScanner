package com.example.biliscanner.parser

import com.example.biliscanner.data.Point
import com.example.biliscanner.data.TextBlock
import com.example.biliscanner.platform.Platform
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 对应 bilibili/ocr/bilibili_card.py 的单元测试。
 * 不接OCR，手动构造 List<TextBlock> 模拟Python OCR识别输出，
 * 验证 BilibiliCardParser.parse() 的 title/up 结果。
 */
class BilibiliCardParserTest {

    private val parser = BilibiliCardParser()

    /**
     * 构造一个模拟OCR识别出的TextBlock，box/score/尺寸字段对本测试无意义，
     * 仅text字段被BilibiliCardParser使用，centerY用于区分卡片在图片中的位置。
     */
    private fun block(text: String, centerY: Double): TextBlock {
        return TextBlock(
            text = text,
            box = listOf(Point(0.0, centerY), Point(1.0, centerY)),
            score = 0.99,
            x1 = 0.0,
            x2 = 100.0,
            y1 = centerY - 10.0,
            y2 = centerY + 10.0,
            centerX = 50.0,
            centerY = centerY,
            width = 100.0,
            height = 20.0
        )
    }

    // =================================================
    // QQ卡片解析
    // =================================================

    @Test
    fun parseQq_extractsTitleAndUp() {
        // 模拟 bilibili/ocr/bilibili_card.py parse_qq 的场景：
        // logo -> 标题(可分多行) -> 噪声(QQ小程序) -> UP主行
        val blocks = listOf(
            block("哔哩哔哩", 100.0),
            block("极限运动", 140.0),
            block("天花板", 160.0),
            block("QQ小程序", 180.0),
            block("UP主老番茄", 200.0)
        )

        val card = parser.parse(blocks, Platform.QQ)

        assertEquals("极限运动天花板", card.title)
        assertEquals("老番茄", card.up)
    }

    // =================================================
    // 微信卡片解析
    // =================================================

    @Test
    fun parseWechat_extractsTitleAndUp() {
        // 模拟 bilibili/ocr/bilibili_card.py parse_wechat 的场景：
        // 标题 -> 微信翻译提示(会被clean清空) -> UP主：名字 -> logo(位于UP主之后)
        val blocks = listOf(
            block("如何用一天时间学会Python", 100.0),
            block("由微信提供翻译支持", 130.0),
            block("UP主：编程侦探", 160.0),
            block("哔哩哔哩", 190.0)
        )

        val card = parser.parse(blocks, Platform.WECHAT)

        assertEquals("如何用一天时间学会Python", card.title)
        assertEquals("编程侦探", card.up)
    }

    // =================================================
    // 多卡片解析：验证每张卡片独立解析，互不影响
    // =================================================

    @Test
    fun parseMultipleCards_eachParsedIndependently() {
        val qqCard = listOf(
            block("哔哩哔哩", 100.0),
            block("秦时明月宣传片", 140.0),
            block("UP主国漫社", 180.0)
        )

        val wechatCard = listOf(
            block("深度解析Kotlin协程", 400.0),
            block("UP主：技术爬爬虾", 440.0),
            block("哔哩哔哩", 470.0)
        )

        val results = listOf(
            parser.parse(qqCard, Platform.QQ),
            parser.parse(wechatCard, Platform.WECHAT)
        )

        assertEquals("秦时明月宣传片", results[0].title)
        assertEquals("国漫社", results[0].up)

        assertEquals("深度解析Kotlin协程", results[1].title)
        assertEquals("技术爬爬虾", results[1].up)
    }

    // =================================================
    // 统计数字行过滤（播放/粉丝/点赞/弹幕），含OCR识别错位场景
    // =================================================

    @Test
    fun isNoise_exactStatLine_isNoise() {
        // raw_ocr_dump.txt img3[13]
        assertEquals(true, parser.isNoise("35.6万播放 2.8万赞 382弹幕"))
    }

    @Test
    fun isNoise_ocrMisrecognizedStatLine_isStillNoise() {
        // raw_ocr_dump.txt img1[10]："播放"被识别成"搔放"，精确子串匹配会漏判，
        // 编辑距离容错应仍能命中"点赞"/"弹幕"两个关键词
        assertEquals(true, parser.isNoise("7.8万搔放3551点赞25弹幕"))
    }

    @Test
    fun isNoise_normalTitleWithDigitsButNoStatKeyword_isNotNoise() {
        assertEquals(false, parser.isNoise("2026年最新Python教程"))
    }

    @Test
    fun parseQq_statLineWithOcrNoise_excludedFromTitle() {
        // 复现 img1 场景：logo -> 粉丝行 -> 标题 -> 统计行(播放被识别成"搔放") -> UP主行
        val blocks = listOf(
            block("啤哩啤哩", 100.0),
            block("114粉丝", 130.0),
            block("apex玩家在线表白", 160.0),
            block("7.8万搔放3551点赞25弹幕", 190.0),
            block("UP主老番茄", 220.0)
        )

        val card = parser.parse(blocks, Platform.QQ)

        assertEquals("apex玩家在线表白", card.title)
        assertEquals("老番茄", card.up)
    }
}
