package com.example.biliscanner.data

/**
 * UI聚合结构：一个识别出的卡片及其对应的B站搜索结果，非Python源码移植。
 */
data class CardMatch(
    val card: BilibiliCard,
    val results: List<SearchResult>
)
