package com.example.biliscanner.parser

/**
 * 从OCR原始文字块中识别B站视频链接（BV号/av号/b23.tv短链），命中时可以跳过标题/UP搜索，
 * 直接用链接本身解析出视频并跳转。
 */
object BvidUrlDetector {

    private val bvRegex = Regex("BV[0-9A-Za-z]{10}")
    private val avRegex = Regex("av(\\d{3,})", RegexOption.IGNORE_CASE)
    private val shortLinkRegex = Regex("(b23\\.tv|bili2233\\.cn)/[0-9A-Za-z]+")

    sealed class Detection {
        data class Bvid(val bvid: String) : Detection()
        data class Aid(val aid: Long) : Detection()
        data class ShortLink(val url: String) : Detection()
    }

    /**
     * OCR有时会把一条URL拆到相邻两行，故同时在"逐行拼空格"和"逐行直接拼接"两种文本上找，
     * 覆盖URL中间被换行切断的情况。
     */
    fun detect(texts: List<String>): List<Detection> {
        val haystacks = listOf(texts.joinToString(" "), texts.joinToString(""))
        val results = mutableListOf<Detection>()

        for (text in haystacks) {
            bvRegex.findAll(text).forEach { results.add(Detection.Bvid(it.value)) }
            avRegex.findAll(text).forEach { m ->
                m.groupValues[1].toLongOrNull()?.let { results.add(Detection.Aid(it)) }
            }
            shortLinkRegex.findAll(text).forEach { results.add(Detection.ShortLink("https://" + it.value)) }
        }

        return results.distinct()
    }
}
