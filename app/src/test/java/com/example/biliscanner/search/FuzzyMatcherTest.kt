package com.example.biliscanner.search

import com.example.biliscanner.data.SearchResult
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 对应 rapidfuzz.fuzz.ratio 的Kotlin实现单测：验证LCS比率计算和rank()排序/过滤逻辑。
 */
class FuzzyMatcherTest {

    private fun result(title: String, author: String, bvid: String = "BV1") = SearchResult(
        title = title,
        author = author,
        bvid = bvid,
        aid = 1L,
        pic = "",
        play = 0L
    )

    @Test
    fun ratio_identicalStrings_is100() {
        assertEquals(100.0, FuzzyMatcher.ratio("哔哩哔哩", "哔哩哔哩"), 0.001)
    }

    @Test
    fun ratio_bothEmpty_is100() {
        assertEquals(100.0, FuzzyMatcher.ratio("", ""), 0.001)
    }

    @Test
    fun ratio_oneEmpty_is0() {
        assertEquals(0.0, FuzzyMatcher.ratio("abc", ""), 0.001)
        assertEquals(0.0, FuzzyMatcher.ratio("", "abc"), 0.001)
    }

    @Test
    fun ratio_completelyDifferent_is0() {
        assertEquals(0.0, FuzzyMatcher.ratio("abc", "xyz"), 0.001)
    }

    @Test
    fun ratio_partialOverlap_matchesLcsFormula() {
        // LCS("abc", "abd") = 2 ("ab") -> 2*2/(3+3)*100 = 66.67
        assertEquals(66.666, FuzzyMatcher.ratio("abc", "abd"), 0.01)
    }

    @Test
    fun rank_emptyResults_returnsEmpty() {
        assertEquals(emptyList<SearchResult>(), FuzzyMatcher.rank(emptyList(), "标题"))
    }

    @Test
    fun rank_filtersToStrongAuthorMatchesWhenAvailable() {
        val wrongAuthor = result(title = "无关但标题字很像目标标题内容", author = "完全不同的人")
        val rightAuthor = result(title = "标题不太像", author = "老番茄")

        val ranked = FuzzyMatcher.rank(listOf(wrongAuthor, rightAuthor), titleKeyword = "目标标题内容", authorKeyword = "老番茄")

        // 作者门槛应该把wrongAuthor挤到候选池之外，即使它标题分更高
        assertEquals("老番茄", ranked.first().author)
    }

    @Test
    fun rank_fallsBackToFullPoolWhenNoAuthorMatchesThreshold() {
        val a = result(title = "标题A", author = "作者甲")
        val b = result(title = "标题目标", author = "作者乙")

        val ranked = FuzzyMatcher.rank(listOf(a, b), titleKeyword = "标题目标", authorKeyword = "完全不相关的名字")

        // 没有候选达到作者门槛时退回全量，按加权分排序，标题分更高的排前面
        assertEquals("标题目标", ranked.first().title)
    }

    @Test
    fun rank_noAuthorKeyword_sortsByTitleOnly() {
        val a = result(title = "完全不像", author = "甲")
        val b = result(title = "目标标题", author = "乙")

        val ranked = FuzzyMatcher.rank(listOf(a, b), titleKeyword = "目标标题", authorKeyword = "")

        assertEquals("目标标题", ranked.first().title)
    }
}
