package com.example.biliscanner.ocr

import android.graphics.Bitmap
import com.example.biliscanner.data.TextBlock

/**
 * OCR识别引擎接口，对应 bilibili/ocr/parser.py 中 self.ocr = PaddleOCR(...) 的抽象。
 * 具体实现（ML Kit / PaddleOCR等）负责把引擎原始输出转换为 TextBlock 列表，
 * 已按置信度过滤（对应 recognize() 中 score < 0.5 的过滤逻辑），此处仅定义契约。
 */
interface OcrEngine {

    /**
     * 输入一张图片，输出识别出的文字块列表。
     */
    fun recognize(bitmap: Bitmap): List<TextBlock>

    /**
     * 释放底层识别器资源。
     */
    fun close()
}
