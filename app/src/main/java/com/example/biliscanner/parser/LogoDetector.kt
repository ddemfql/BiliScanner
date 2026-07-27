package com.example.biliscanner.parser

/**
 * "哔哩哔哩"logo文字体积很小，ML Kit经常识别出各种混乱变体（长哩啤哩、啤囉_哩等），
 * 精确关键词列表长期打地鼠打不完，改用编辑距离容错匹配。
 * 供LayoutParser（版面切分锚点）、BilibiliCardParser（整行丢弃）、校准流程（定位logo）共用。
 */
object LogoDetector {

    private val LOGO_KEYS = listOf(
        "哔哩哔哩", "哗哩哗哩", "哗哩哔哩", "啤哩啤哩", "啤哩哔哩", "哔哩啤哩",
        "哔哩", "哗哩", "啤哩"
    )

    fun isLogo(text: String): Boolean {
        val candidate = text.trim()
        if (LOGO_KEYS.any { candidate.contains(it) }) return true
        return candidate.length in 3..6 && LOGO_KEYS.any { levenshtein(candidate, it) <= 2 }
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
