package com.example.biliscanner

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.biliscanner.calibration.CalibrationStore
import com.example.biliscanner.ocr.MlKitOcrEngine
import com.example.biliscanner.ocr.OcrParser
import com.example.biliscanner.parser.BvidUrlDetector
import com.example.biliscanner.search.BiliSearchClient
import com.example.biliscanner.search.FuzzyMatcher
import com.example.biliscanner.search.VideoUrlResolver
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 诊断用：跑真实 OCR -> 卡片解析 -> 搜索/排序 pipeline，针对四张真机测试图，
 * 把每一步的中间结果打到logcat，供人工核对识别/搜索环节谁出了问题。
 * 不做assert，纯观测。
 */
@RunWith(AndroidJUnit4::class)
class PipelineDiagnosticTest {

    private val tag = "PipelineDiag"

    @Test
    fun dumpPipelineForTestImages() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val calibrationStore = CalibrationStore(context)
        val ocrEngine = MlKitOcrEngine()
        val ocrParser = OcrParser(ocrEngine, calibrationStore)
        val searchClient = BiliSearchClient()
        val urlResolver = VideoUrlResolver()

        val assetManager = InstrumentationRegistry.getInstrumentation().context.assets

        for (name in listOf("test_images/img1.png", "test_images/img2.png", "test_images/img3.png", "test_images/img4.png")) {
            Log.i(tag, "===== $name =====")
            val bitmap = assetManager.open(name).use { BitmapFactory.decodeStream(it) }
            if (bitmap == null) {
                Log.e(tag, "$name 解码失败")
                continue
            }

            val (blocks, cards) = ocrParser.parseWithBlocks(bitmap)
            Log.i(tag, "OCR文字块(${blocks.size}): " + blocks.joinToString(" | ") { it.text })
            Log.i(tag, "切出卡片数: ${cards.size}")

            val urlDetections = BvidUrlDetector.detect(blocks.map { it.text })
            if (urlDetections.isNotEmpty()) {
                Log.i(tag, "检测到链接: $urlDetections")
                for (detection in urlDetections) {
                    val bvid = urlResolver.resolve(detection)
                    val info = bvid?.let { urlResolver.fetchVideoInfo(it) }
                    Log.i(tag, "  链接解析 -> bvid=$bvid info=${info?.title}/${info?.author}")
                }
            }

            cards.forEachIndexed { index, card ->
                Log.i(tag, "卡片#$index title=\"${card.title}\" up=\"${card.up}\"")

                val upResults = if (card.up.isNotBlank()) searchClient.search(card.up) else emptyList()
                val titleResults = if (card.title.isNotBlank()) searchClient.search(card.title) else emptyList()
                Log.i(tag, "  up搜索(\"${card.up}\")结果数=${upResults.size}: " +
                    upResults.joinToString(" | ") { "${it.title}/${it.author}/${it.bvid}" })
                Log.i(tag, "  title搜索(\"${card.title}\")结果数=${titleResults.size}: " +
                    titleResults.joinToString(" | ") { "${it.title}/${it.author}/${it.bvid}" })

                val merged = (upResults + titleResults).distinctBy { it.bvid }
                val ranked = FuzzyMatcher.rank(merged, titleKeyword = card.title, authorKeyword = card.up)
                Log.i(tag, "  合并候选=${merged.size} 排序后前5: " +
                    ranked.take(5).joinToString(" | ") { "${it.title}/${it.author}/${it.bvid} score=${it.score}" })
            }
        }

        ocrEngine.close()
    }
}
