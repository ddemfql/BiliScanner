package com.example.biliscanner.parser

import com.example.biliscanner.data.BilibiliCard
import com.example.biliscanner.data.TextBlock
import com.example.biliscanner.platform.Platform

/**
 * 对应 bilibili/ocr/bilibili_card.py BilibiliCardParser。
 */
class BilibiliCardParser {

    companion object {
        /**
         * "UP主"徽标文字体积小、字体特殊，ML Kit经常识别错位（如"UP主"->"UPE"），
         * 用宽松匹配代替精确文本比对，只要求出现"UP"+至多1个任意字符（代表"主"或其误识别）
         * （可选跟冒号）。之前是{0,2}，在没有冒号分隔、名字紧跟徽标之后时（如"UP主老番茄"）
         * 会贪婪多吃1个不该吃的字符，把名字开头吞掉（2026-07-27修）。
         */
        private val UP_MARKER = Regex("UP.{0,1}[:：]?")

        /**
         * logo文字可能被识别成完全生僻的变体，且行内常混入其他小图标残留文字（如"AE哔哩哔哩"），
         * 逐子串比对容易漏斩，这里对整行做编辑距离容错（LogoDetector），命中则整行都当作logo噪声丢弃，
         * 而不是只挖掉匹配到的子串、放行残留文字进标题。
         */
        fun isLogoLine(text: String): Boolean = LogoDetector.isLogo(text)

        /**
         * 播放/粉丝/点赞/弹幕这类统计数字行，ML Kit经常把关键词识别错位
         * （如"播放"->"搔放"），精确子串匹配会漏判，导致整行统计数字混入标题
         * （见 raw_ocr_dump.txt img1[10]"7.8万搔放3551点赞25弹幕"）。同logo一样
         * 改用编辑距离容错：只要求数字行里出现某关键词的近似串（≤1字编辑距离）。
         * 用"含数字"兜底防止误伤正常标题里偶然出现的近似两字组合。
         */
        private val STAT_KEYWORDS = listOf("播放", "粉丝", "点赞", "弹幕", "关注", "收藏", "评论")

        fun isStatLine(text: String): Boolean {
            if (text.none { it.isDigit() }) return false
            return STAT_KEYWORDS.any { keyword ->
                text.contains(keyword) || (0..text.length - keyword.length).any { i ->
                    levenshtein(text.substring(i, i + keyword.length), keyword) <= 1
                }
            }
        }

        private fun levenshtein(a: String, b: String): Int {
            val dp = Array(a.length + 1) { IntArray(b.length + 1) }
            for (i in 0..a.length) dp[i][0] = i
            for (j in 0..b.length) dp[0][j] = j
            for (i in 1..a.length) {
                for (j in 1..b.length) {
                    dp[i][j] = if (a[i - 1] == b[j - 1]) {
                        dp[i - 1][j - 1]
                    } else {
                        1 + minOf(dp[i - 1][j], dp[i][j - 1], dp[i - 1][j - 1])
                    }
                }
            }
            return dp[a.length][b.length]
        }
    }

    /**
     * 对应 BilibiliCardParser.clean(text)。
     * Python版本兼容dict/str两种输入(取"text"字段)，Kotlin侧输入固定为TextBlock.text，
     * 故直接以String为参数，省略dict分支。
     */
    fun clean(text: String): String {
        if (text.isEmpty()) {
            return ""
        }

        var result = text.replace("\n", "")

        // =====================
        // 去B站logo
        // =====================
        val logos = listOf("哔哩哔哩", "哗哩哗哩", "哗哩哔哩", "啤哩啤哩", "啤哩哔哩", "哔哩啤哩")
        for (x in logos) {
            result = result.replace(x, "")
        }

        // =====================
        // 去时间
        // =====================
        result = result.replace(Regex("\\d{1,2}:\\d{2}"), "")
        result = result.replace(Regex("(昨天|今天|周[一二三四五六日])"), "")

        // =====================
        // 去粉丝/播放
        // =====================
        result = result.replace(Regex("\\d+(\\.\\d+)?万粉丝"), "")
        result = result.replace(Regex("\\d+(\\.\\d+)?万播放"), "")

        // =====================
        // 微信翻译
        // =====================
        result = result.replace("由微信提供翻译支持", "")
        result = result.replace("由微信提供翻译", "")

        // =====================
        // 聊天昵称
        //
        // 陈宇昂(A29)
        //
        // =====================
        result = result.replace(Regex("[^\\s]+\\(.*?\\)"), "")

        return result.trim()
    }

    /**
     * 对应 BilibiliCardParser.is_noise(text)
     */
    fun isNoise(text: String): Boolean {
        if (text.isEmpty()) {
            return true
        }

        if (isStatLine(text)) return true

        val noises = listOf("QQ小程序", "微信小程序", "翻译支持")
        for (n in noises) {
            if (text.contains(n)) {
                return true
            }
        }

        return false
    }

    /**
     * 对应 BilibiliCardParser.parse(blocks, platform)
     */
    fun parse(blocks: List<TextBlock>, platform: Platform): BilibiliCard {
        val cleanBlocks = mutableListOf<String>()

        for (b in blocks) {
            // logo所在整行经常混入其他小图标的残留文字（如"AE哔哩哔哩"），
            // 只挖掉logo子串会放行残留文字进标题，这里整行丢弃。
            if (isLogoLine(b.text)) continue
            val t = clean(b.text)
            if (t.isNotEmpty()) {
                cleanBlocks.add(t)
            }
        }

        return if (platform == Platform.QQ) {
            parseQq(cleanBlocks)
        } else {
            parseWechat(cleanBlocks)
        }
    }

    // =================================================
    //
    // QQ
    //
    // 标题
    //
    // 名字+UP主
    //
    // =================================================

    private fun parseQq(texts: List<String>): BilibiliCard {
        val title = mutableListOf<String>()
        var up = ""
        var upIndex = -1

        for ((i, t) in texts.withIndex()) {
            val match = UP_MARKER.find(t)
            if (match != null) {
                upIndex = i
                up = t.replace(match.value, "").trim()
                break
            }
        }

        if (upIndex == -1) {
            // 没找到"UP主"徽标行（ML Kit漏识别时会发生）——退回微信同款兜底：
            // 把区域内所有非噪声行都当标题，保证至少能拿到搜索词，而不是title/up全空。
            for (t in texts) {
                if (!isNoise(t)) {
                    title.add(t)
                }
            }
        } else {
            // UP主徽标行本身若为空（如"UP:"未带名字），紧邻上方那一行是名称；
            // 名称之前的所有非噪声行才是标题。UP主行之前的所有非噪声行都算标题的话，
            // 名称行也会被并入标题——这里单独把名称行摘出来。
            val borrowedFromPrevLine = up.isEmpty() && upIndex > 0
            if (borrowedFromPrevLine) {
                up = texts[upIndex - 1]
            }
            // titleEnd只在"名称借用自上一行"时才需要-1去掉那一行；
            // 名称和徽标同行时upIndex本身就是标题终点，不能再减1，否则会把
            // 唯一一行标题也排除掉（之前误用"up是否为空"当作判断依据，两者不等价，
            // up在直接从徽标行取到名称时也非空，2026-07-27修）。
            val titleEnd = if (borrowedFromPrevLine) upIndex - 1 else upIndex
            if (titleEnd > 0) {
                for (t in texts.subList(0, titleEnd)) {
                    if (!isNoise(t)) {
                        title.add(t)
                    }
                }
            }
        }

        return BilibiliCard(
            title = title.joinToString(separator = "").trim(),
            up = up
        )
    }

    // =================================================
    //
    // 微信
    //
    // 标题
    //
    // UP主：名字
    //
    // =================================================

    private fun parseWechat(texts: List<String>): BilibiliCard {
        val title = mutableListOf<String>()
        var up = ""
        var upIndex = -1

        for ((i, t) in texts.withIndex()) {
            val match = UP_MARKER.find(t)
            if (match != null) {
                upIndex = i
                up = t.replace(match.value, "").trim()
                break
            }
        }

        // 找标题
        if (upIndex != -1) {
            for (t in texts.subList(0, upIndex)) {
                if (!isNoise(t)) {
                    title.add(t)
                }
            }
        } else {
            // 没有UP行
            // 保守取前面文字
            for (t in texts) {
                if (!isNoise(t)) {
                    title.add(t)
                }
            }
        }

        return BilibiliCard(
            title = title.joinToString(separator = "").trim(),
            up = up
        )
    }
}
