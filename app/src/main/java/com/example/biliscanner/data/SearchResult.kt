package com.example.biliscanner.data

/**
 * 对应B站搜索结果 dict，字段合并自两个Python来源：
 * - bilibili/api_search.py search_bilibili()：title/author/bvid/aid/pic/play/like
 * - bilibili/search.py filter_result()：score/title/author/bvid/aid/play/pic
 *
 * like 仅 api_search.py 有，score 仅 search.py（rapidfuzz匹配度）有，
 * 故两字段设为可空以对齐两个来源各自的dict形态。
 */
data class SearchResult(
    val title: String,
    val author: String,
    val bvid: String,
    val aid: Long,
    val pic: String,
    val play: Long,
    val like: Long? = null,
    val score: Double? = null
)
