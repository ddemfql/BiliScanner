package com.example.biliscanner.data

/**
 * 对应 bilibili/ocr/parser.py OCRParser.recognize() 返回的 block dict：
 * {"text", "box", "score", "x1", "x2", "y1", "y2", "center_x", "center_y", "width", "height"}
 */
data class TextBlock(
    val text: String,
    val box: List<Point>,
    val score: Double,
    val x1: Double,
    val x2: Double,
    val y1: Double,
    val y2: Double,
    val centerX: Double,
    val centerY: Double,
    val width: Double,
    val height: Double
)

/**
 * 对应 Python box 中的单个坐标点 [x, y]
 */
data class Point(
    val x: Double,
    val y: Double
)
