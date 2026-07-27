package com.example.biliscanner.data

/**
 * 对应 bilibili/ocr/bilibili_card.py BilibiliCardParser.parse_qq() / parse_wechat()
 * 返回的 dict：{"title", "up"}
 */
data class BilibiliCard(
    val title: String,
    val up: String
)
