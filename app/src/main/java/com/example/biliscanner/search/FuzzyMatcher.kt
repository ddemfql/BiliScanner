package com.example.biliscanner.search

import com.example.biliscanner.data.SearchResult
import kotlin.math.max

/**
 * 对应 bilibili/search.py 中依赖 rapidfuzz.fuzz.ratio 的匹配逻辑。
 * rapidfuzz.fuzz.ratio 基于 indel距离：ratio = (len(a)+len(b)-indel距离) / (len(a)+len(b)) * 100，
 * 等价于 2*LCS(a,b) / (len(a)+len(b)) * 100，用标准LCS动态规划实现。
 */
object FuzzyMatcher {

    /**
     * 对应 rapidfuzz.fuzz.ratio(a, b)，返回 0..100 的相似度。
     */
    fun ratio(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) {
            return 100.0
        }
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0
        }

        val lcs = longestCommonSubsequence(a, b)
        return 2.0 * lcs / (a.length + b.length) * 100.0
    }

    private fun longestCommonSubsequence(a: String, b: String): Int {
        val n = a.length
        val m = b.length
        val dp = IntArray(m + 1)

        for (i in 1..n) {
            var prevDiag = 0
            for (j in 1..m) {
                val temp = dp[j]
                dp[j] = if (a[i - 1] == b[j - 1]) {
                    prevDiag + 1
                } else {
                    max(dp[j], dp[j - 1])
                }
                prevDiag = temp
            }
        }

        return dp[m]
    }

    /**
     * 作者名相似度门槛：搜索接口是按关键词搜标题/简介，不是按UP过滤，返回的候选里
     * 经常混入作者完全不同、只是标题碰巧沾了几个字的视频。取max(authorScore, titleScore)
     * 会让这类"标题碰巧重合但作者不对"的候选排到最前——加一道作者门槛先把明显不是
     * 目标UP的候选筛掉，再在剩下的里比综合分。
     */
    private const val AUTHOR_MATCH_THRESHOLD = 55.0

    /**
     * 微信卡片标题经常被聊天气泡文字污染，不再用score>=60硬过滤（很容易把真结果也过滤掉），
     * 改成"不设门槛，取重合率最高的几个"——搜索是按UP名找的，结果本身已经是该UP的视频列表，
     * 这里只需要在这些候选里排出标题最接近的那个即可。
     *
     * 排序改为：若有作者名，先筛出作者相似度达门槛的候选（筛不出再退回全量），
     * 再按"作者分*0.5+标题分*0.5"加权排序，而不是直接取两者较大值——
     * 单看较大值时，一个作者完全不对但标题字符碰巧重合较多的视频，会盖过作者对但
     * 标题因OCR污染分数略低的正确视频。
     */
    fun rank(results: List<SearchResult>, titleKeyword: String, authorKeyword: String = ""): List<SearchResult> {
        if (results.isEmpty()) return results

        val hasAuthor = authorKeyword.isNotBlank()
        val hasTitle = titleKeyword.isNotBlank()

        val candidates = if (hasAuthor) {
            val strongAuthorMatches = results.filter { ratio(authorKeyword, it.author) >= AUTHOR_MATCH_THRESHOLD }
            strongAuthorMatches.ifEmpty { results }
        } else {
            results
        }

        return candidates
            .map { r ->
                val authorScore = if (hasAuthor) ratio(authorKeyword, r.author) else 0.0
                val titleScore = if (hasTitle) ratio(titleKeyword, r.title) else 0.0
                val score = when {
                    hasAuthor && hasTitle -> authorScore * 0.5 + titleScore * 0.5
                    hasAuthor -> authorScore
                    else -> titleScore
                }
                r.copy(score = score)
            }
            .sortedByDescending { it.score }
    }
}
