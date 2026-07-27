package com.example.biliscanner.parser

import android.graphics.Bitmap
import android.graphics.Color
import com.example.biliscanner.data.TextBlock
import com.example.biliscanner.platform.Platform
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 对应 bilibili/ocr/layout.py LayoutParser。
 *
 * 已校准（qqHeight/wechatHeight非空）时：logo+固定高度直接切区间，不再猜边界。
 * 未校准时退回启发式：
 * QQ: 以"哔哩哔哩"logo为锚点，按centerY区间切割卡片。
 * 微信: 以logo为底部锚点，向上找最近的UP主行，再从UP主行向上扩展标题，
 * 用block右侧背景色采样判断是否已越过卡片进入聊天背景区域。
 */
class LayoutParser(
    private val qqHeight: Float? = null,
    private val wechatHeight: Float? = null
) {

    companion object {
        private val CHAT_BG = doubleArrayOf(237.0, 237.0, 237.0)
        private const val CHAT_BG_THRESHOLD = 20.0
    }

    private fun isLogo(text: String): Boolean = LogoDetector.isLogo(text)

    /**
     * 播放量文字比logo大得多，识别稳定得多，作为logo识别失败时的补充锚点。
     */
    private fun isPlayCount(text: String): Boolean = text.contains("播放")

    /**
     * 粉丝数几乎每张卡片都有且字号不小，作为logo和播放量锚点都识别失败时的最后一层兜底。
     * 它在卡片内的相对位置不如logo/播放量稳定，但作为兜底的兜底，有锚点切总比切不出卡片好。
     */
    private fun isFanCount(text: String): Boolean = text.contains("粉丝")

    /**
     * 三级兜底：logo优先；全无logo退到播放量；两者都没有再退到粉丝数。
     * 同一级内不与其他级混用——否则同一张卡片的多个锚点会被当成不同卡片，把一张卡片切裂成两张。
     */
    private fun findAnchors(blocks: List<TextBlock>): List<TextBlock> {
        val logoAnchors = blocks.filter { isLogo(it.text) }.sortedBy { it.centerY }
        if (logoAnchors.isNotEmpty()) return logoAnchors
        val playAnchors = blocks.filter { isPlayCount(it.text) }.sortedBy { it.centerY }
        if (playAnchors.isNotEmpty()) return playAnchors
        return blocks.filter { isFanCount(it.text) }.sortedBy { it.centerY }
    }

    /**
     * 与BilibiliCardParser.UP_MARKER同样的容错逻辑："UP主"徽标可能被识别成"UPE"等变体。
     */
    private val upMarker = Regex("UP.{0,2}[:：]?")

    private fun isUp(text: String): Boolean = upMarker.containsMatchIn(text)

    private val chatNicknameLine = Regex("^[^\\s]+\\(.*?\\)$")
    private val timeOnlyLine = Regex("^\\d{1,2}:\\d{2}$")
    // 微信群聊气泡上方的发送者昵称行：纯2~4个中文字符，不含其他任何符号/数字。
    // 限制到4字以内是为了避免误伤真实的短标题（真实标题基本都带标点/数字/emoji/英文）。
    private val bareSenderNameLine = Regex("^[\\u4e00-\\u9fa5]{2,4}$")

    /**
     * 标题向上扩展时的硬性停止标记：翻译角标、纯聊天昵称行、纯时间行、悬浮球自身"识别"标签。
     * 背景色采样在实测中不够稳定（会漏判卡片外的聊天气泡为"卡片背景"），
     * 一旦扫到这些明确不属于卡片内容的行，直接停止扩展，不再继续往上找。
     */
    private fun isStopMarker(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.contains("由微信提供翻译")) return true
        if (chatNicknameLine.matches(trimmed)) return true
        if (timeOnlyLine.matches(trimmed)) return true
        if (trimmed == "识别") return true
        if (bareSenderNameLine.matches(trimmed)) return true
        return false
    }

    fun splitCards(bitmap: Bitmap, blocks: List<TextBlock>, platform: Platform): List<List<TextBlock>> {
        return if (platform == Platform.QQ) {
            val height = qqHeight
            if (height != null) splitQqCalibrated(blocks, height) else splitQq(blocks)
        } else {
            val height = wechatHeight
            if (height != null) splitWechatCalibrated(blocks, height) else splitWechat(bitmap, blocks)
        }
    }

    // =================================================
    // 已校准：logo + 固定高度直接切区间
    // QQ的logo在卡片顶部，微信的logo在卡片底部
    // =================================================

    private fun splitQqCalibrated(blocks: List<TextBlock>, height: Float): List<List<TextBlock>> {
        val logos = findAnchors(blocks)
        return logos.mapNotNull { logo ->
            val start = logo.centerY - 30
            val end = logo.centerY + height
            val card = blocks.filter { it.centerY in start..end }.sortedBy { it.centerY }
            card.ifEmpty { null }
        }
    }

    private fun splitWechatCalibrated(blocks: List<TextBlock>, height: Float): List<List<TextBlock>> {
        val logos = findAnchors(blocks)
        return logos.mapNotNull { logo ->
            val start = logo.centerY - height
            val end = logo.centerY + 30
            val card = blocks.filter { it.centerY in start..end }.sortedBy { it.centerY }
            card.ifEmpty { null }
        }
    }

    // =================================================
    // QQ（不修改）
    // logo顶部
    // =================================================

    private fun splitQq(blocks: List<TextBlock>): List<List<TextBlock>> {
        val logos = findAnchors(blocks)
        // "QQ小程序"是卡片底部的固定文案，比下一张logo更可靠的卡片边界——
        // 用下一张logo当边界会把两张卡片之间的聊天记录也吞进当前卡片。
        val footers = blocks.filter { it.text.contains("QQ小程序") }.sortedBy { it.centerY }

        val cards = mutableListOf<List<TextBlock>>()

        for (i in logos.indices) {
            val logo = logos[i]
            val start = logo.centerY
            val nextLogoY = if (i + 1 < logos.size) logos[i + 1].centerY else Double.MAX_VALUE
            val footer = footers.firstOrNull { it.centerY > start && it.centerY < nextLogoY }
            val end = footer?.centerY ?: (if (nextLogoY != Double.MAX_VALUE) nextLogoY else start + 1500)

            val card = blocks.filter { b ->
                val y = b.centerY
                start - 30 <= y && y <= end
            }

            if (card.isNotEmpty()) {
                cards.add(card)
            }
        }

        return cards
    }

    // =================================================
    // 微信：从logo向上锚定UP主，再向上扩展标题
    // 使用block右侧背景颜色判断是否到达聊天区域
    // =================================================

    /**
     * 采样block右侧背景颜色（x2+10 起宽120px）
     * 对应Python _sample_bg：region.reshape(-1,3).mean(axis=0)
     */
    private fun sampleBg(bitmap: Bitmap, block: TextBlock): DoubleArray {
        val w = bitmap.width
        val h = bitmap.height

        val y1 = max(0, block.y1.toInt())
        val y2 = minOf(h, block.y2.toInt())
        val xStart = minOf(w, block.x2.toInt() + 10)
        val xEnd = minOf(w, xStart + 120)

        if (xEnd <= xStart || y2 <= y1) {
            return CHAT_BG.copyOf()
        }

        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var count = 0

        for (y in y1 until y2) {
            for (x in xStart until xEnd) {
                val pixel = bitmap.getPixel(x, y)
                sumR += Color.red(pixel)
                sumG += Color.green(pixel)
                sumB += Color.blue(pixel)
                count++
            }
        }

        if (count == 0) {
            return CHAT_BG.copyOf()
        }

        return doubleArrayOf(sumR / count, sumG / count, sumB / count)
    }

    /**
     * 对应Python _is_chat_bg：np.linalg.norm(color - _CHAT_BG) < threshold
     */
    private fun isChatBg(color: DoubleArray, threshold: Double = CHAT_BG_THRESHOLD): Boolean {
        val dr = color[0] - CHAT_BG[0]
        val dg = color[1] - CHAT_BG[1]
        val db = color[2] - CHAT_BG[2]
        val norm = sqrt(dr * dr + dg * dg + db * db)
        return norm < threshold
    }

    private fun splitWechat(bitmap: Bitmap, blocks: List<TextBlock>): List<List<TextBlock>> {
        val sortedBlocks = blocks.sortedBy { it.centerY }
        val logos = findAnchors(blocks)

        if (logos.isEmpty()) {
            return splitWechatOcr(blocks)
        }

        val cards = mutableListOf<List<TextBlock>>()

        for ((logoIndex, logo) in logos.withIndex()) {
            val logoCy = logo.centerY
            // 上一张卡片的锚点作为本次扩展的下界，防止越过上一张卡片继续往上扫聊天记录
            val prevLogoCy = if (logoIndex > 0) logos[logoIndex - 1].centerY else -1.0

            // logo上方、上一张卡片锚点下方的blocks，最近的在最前（降序）
            val aboveDesc = sortedBlocks
                .filter { it.centerY < logoCy && it.centerY > prevLogoCy }
                .sortedByDescending { it.centerY }

            if (aboveDesc.isEmpty()) {
                continue
            }

            // 找离logo最近的UP主行
            var upBlock: TextBlock? = null
            var upPos = -1
            for ((i, b) in aboveDesc.withIndex()) {
                if (isUp(b.text)) {
                    upBlock = b
                    upPos = i
                    break
                }
            }

            val resolvedUpBlock = upBlock ?: continue

            // 卡片核心：UP主行到logo之间所有blocks
            val card = sortedBlocks
                .filter { it.centerY in resolvedUpBlock.centerY..logoCy }
                .toMutableList()

            // 从UP主行往上扩展标题
            // 连续两个block背景接近聊天区域且间距较大才停止
            var consecutiveChatBg = 0
            var prevB = resolvedUpBlock

            for (b in aboveDesc.subList(upPos + 1, aboveDesc.size)) {
                if (isStopMarker(b.text)) {
                    break
                }

                val bg = sampleBg(bitmap, b)
                val isChat = isChatBg(bg)

                val yGap = prevB.centerY - b.centerY
                val blockH = max(1.0, b.y2 - b.y1)
                val tight = yGap < blockH * 2.5

                if (isChat && !tight) {
                    consecutiveChatBg++
                    if (consecutiveChatBg >= 2) {
                        break
                    }
                    card.add(b)
                } else {
                    consecutiveChatBg = 0
                    card.add(b)
                }

                prevB = b
            }

            card.sortBy { it.centerY }
            cards.add(card)
        }

        return cards
    }

    // =================================================
    // 微信OCR备用方案（无logo时使用）
    // =================================================

    private fun splitWechatOcr(blocks: List<TextBlock>): List<List<TextBlock>> {
        val logos = findAnchors(blocks)

        val cards = mutableListOf<List<TextBlock>>()

        for (logo in logos) {
            val ly = logo.centerY
            val temp = blocks.filter { it.centerY <= ly }.sortedBy { it.centerY }
            cards.add(temp)
        }

        return cards
    }
}
