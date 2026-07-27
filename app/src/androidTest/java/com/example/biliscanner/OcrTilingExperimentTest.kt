package com.example.biliscanner

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.biliscanner.data.TextBlock
import com.example.biliscanner.ocr.MlKitOcrEngine
import com.example.biliscanner.ocr.OcrEngine
import com.example.biliscanner.ocr.TiledOcrEngine
import com.example.biliscanner.ocr.UpscalingOcrEngine
import com.example.biliscanner.parser.LogoDetector
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 实验用：对比不同切条/放大配置下，ML Kit对B站logo/UP主标记/播放字样这类小字的识别准确率，
 * 用来回答"分块避免压缩"这个思路到底有没有把900px这个条高调对——不做assert，纯观测，
 * 结果打到logcat供人工核对，跑完把结论回填PROGRESS.md。
 *
 * UP主/播放用精确子串打分，反映OCR原始输出没有被容错逻辑掩盖。
 * logo则改用生产环境实际使用的LogoDetector模糊匹配打分（2026-07-27），
 * 因为"哔哩哔哩"精确子串命中率极低但不代表生产环境真实表现——
 * LogoDetector的编辑距离容错本来就是为了兜住这些变体，脱离它单独看logo指标没有意义。
 */
@RunWith(AndroidJUnit4::class)
class OcrTilingExperimentTest {

    private val tag = "OcrExperiment"

    /**
     * 人工看图核对出的锚点数量，作为打分基准。
     * logo应识别为"哔哩哔哩"，UP主标记应含"UP主"，播放量应含"播放"字样。
     */
    private data class ExpectedCounts(val logo: Int, val upMarker: Int, val playCount: Int)

    private val expected = mapOf(
        "test_images/img1.png" to ExpectedCounts(logo = 2, upMarker = 2, playCount = 2),
        "test_images/img2.png" to ExpectedCounts(logo = 2, upMarker = 2, playCount = 2),
        "test_images/img3.png" to ExpectedCounts(logo = 1, upMarker = 1, playCount = 1),
        "test_images/img4.png" to ExpectedCounts(logo = 1, upMarker = 1, playCount = 1)
    )

    private data class Config(val label: String, val build: (OcrEngine) -> OcrEngine)

    private val configs = listOf(
        Config("baseline_no_tiling") { delegate -> delegate },
        Config("tiled_900_250") { delegate -> TiledOcrEngine(delegate, stripHeight = 900, overlapPx = 250) },
        Config("tiled_500_150") { delegate -> TiledOcrEngine(delegate, stripHeight = 500, overlapPx = 150) },
        Config("tiled_300_100") { delegate -> TiledOcrEngine(delegate, stripHeight = 300, overlapPx = 100) },
        Config("tiled_900_250_upscale2x") { delegate ->
            TiledOcrEngine(UpscalingOcrEngine(delegate, 2.0), stripHeight = 900, overlapPx = 250)
        },
        Config("tiled_500_150_upscale2x") { delegate ->
            TiledOcrEngine(UpscalingOcrEngine(delegate, 2.0), stripHeight = 500, overlapPx = 150)
        },
        Config("tiled_300_100_upscale2x") { delegate ->
            TiledOcrEngine(UpscalingOcrEngine(delegate, 2.0), stripHeight = 300, overlapPx = 100)
        }
    )

    private fun countMatches(blocks: List<TextBlock>, needle: String): Int =
        blocks.count { it.text.contains(needle) }

    /**
     * logo命中改用生产环境实际使用的LogoDetector模糊匹配打分，
     * 而不是"哔哩哔哩"精确子串——精确子串只能反映OCR原始信号，
     * 掩盖了生产环境本来就有的编辑距离容错，会低估logo识别的实际可用性。
     */
    private fun countLogoMatches(blocks: List<TextBlock>): Int =
        blocks.count { LogoDetector.isLogo(it.text) }

    @Test
    fun compareConfigsAcrossTestImages() {
        val assetManager = InstrumentationRegistry.getInstrumentation().context.assets
        val imageNames = listOf(
            "test_images/img1.png",
            "test_images/img2.png",
            "test_images/img3.png",
            "test_images/img4.png"
        )

        // configLabel -> Triple(logo命中数, UP主命中数, 播放命中数) 累加
        val totals = LinkedHashMap<String, IntArray>()
        configs.forEach { totals[it.label] = intArrayOf(0, 0, 0) }

        for (config in configs) {
            Log.i(tag, "===== 配置: ${config.label} =====")
            val delegate = MlKitOcrEngine()
            val engine = config.build(delegate)

            for (name in imageNames) {
                val bitmap = assetManager.open(name).use { BitmapFactory.decodeStream(it) }
                val blocks = engine.recognize(bitmap)

                val logoHits = countLogoMatches(blocks)
                val upHits = countMatches(blocks, "UP主")
                val playHits = countMatches(blocks, "播放")

                val exp = expected[name]!!
                Log.i(
                    tag,
                    "[${config.label}] $name: logo=$logoHits/${exp.logo} up主=$upHits/${exp.upMarker} " +
                        "播放=$playHits/${exp.playCount} | 原始文字块: " +
                        blocks.joinToString(" | ") { it.text }
                )

                totals[config.label]!![0] += logoHits
                totals[config.label]!![1] += upHits
                totals[config.label]!![2] += playHits
            }

            engine.close()
        }

        val expLogoTotal = expected.values.sumOf { it.logo }
        val expUpTotal = expected.values.sumOf { it.upMarker }
        val expPlayTotal = expected.values.sumOf { it.playCount }

        Log.i(tag, "========== 汇总矩阵（4张图合计，期望 logo=$expLogoTotal up主=$expUpTotal 播放=$expPlayTotal） ==========")
        for (config in configs) {
            val (logo, up, play) = totals[config.label]!!
            Log.i(tag, "配置=${config.label} logo命中=$logo/$expLogoTotal up主命中=$up/$expUpTotal 播放命中=$play/$expPlayTotal")
        }
    }
}
