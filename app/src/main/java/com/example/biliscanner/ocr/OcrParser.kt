package com.example.biliscanner.ocr

import android.graphics.Bitmap
import com.example.biliscanner.calibration.CalibrationStore
import com.example.biliscanner.data.BilibiliCard
import com.example.biliscanner.data.TextBlock
import com.example.biliscanner.parser.BilibiliCardParser
import com.example.biliscanner.parser.LayoutParser
import com.example.biliscanner.platform.PlatformDetector

/**
 * 对应 bilibili/ocr/parser.py 的 OCRParser。
 *
 * 当前阶段仅迁移 recognize() 对应的数据流：Bitmap -> OcrEngine -> List<TextBlock>。
 * parse() 中平台识别(PlatformDetector)/卡片切分(LayoutParser)/卡片解析(BilibiliCardParser)
 * 尚未接入，将在后续阶段补上。
 */
class OcrParser(
    private val ocrEngine: OcrEngine,
    private val calibrationStore: CalibrationStore
) {
    private val platform = PlatformDetector()
    private val layout = LayoutParser(
        qqHeight = calibrationStore.getQqHeight(),
        wechatHeight = calibrationStore.getWechatHeight()
    )
    private val card = BilibiliCardParser()

    /**
     * 对应 OCRParser.recognize(image)
     */
    fun recognize(bitmap: Bitmap): List<TextBlock> {
        return ocrEngine.recognize(bitmap)
    }

    /**
     * 对应 OCRParser.parse(image_path)。
     * Python版本从文件路径读图并打印中间调试信息，Kotlin侧直接接收已解码的Bitmap，省略打印。
     */
    fun parse(bitmap: Bitmap): List<BilibiliCard> = parseWithBlocks(bitmap).second

    /**
     * 同时把OCR原始文字块也返回出去，供调用方做卡片解析之外的用途（如BvidUrlDetector扫链接），
     * 避免同一张截图对ML Kit识别两次。
     */
    fun parseWithBlocks(bitmap: Bitmap): Pair<List<TextBlock>, List<BilibiliCard>> {
        val blocks = recognize(bitmap)
        android.util.Log.d("BiliScanner", "OCR原始文字块(${blocks.size}个): " + blocks.joinToString(" | ") { it.text })
        val detectedPlatform = platform.detect(blocks)
        val cards = layout.splitCards(bitmap, blocks, detectedPlatform)
        return blocks to cards.map { card.parse(it, detectedPlatform) }
    }
}
