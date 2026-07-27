package com.example.biliscanner.platform

import com.example.biliscanner.data.TextBlock

/**
 * 对应 bilibili/ocr/platform.py 中的 Platform 判定结果："qq" / "wechat"
 */
enum class Platform {
    QQ,
    WECHAT
}

/**
 * 对应 bilibili/ocr/platform.py PlatformDetector。
 *
 * QQ: 有 "QQ小程序"
 * 微信: 没有 "QQ小程序"
 */
class PlatformDetector {

    /**
     * 对应 PlatformDetector.detect(blocks)
     */
    fun detect(blocks: List<TextBlock>): Platform {
        val allText = blocks.joinToString(separator = "") { it.text }

        // QQ唯一特征
        if (allText.contains("QQ小程序") || allText.contains("QQQ小程序")) {
            return Platform.QQ
        }

        // 没有QQ小程序就是微信
        return Platform.WECHAT
    }
}
