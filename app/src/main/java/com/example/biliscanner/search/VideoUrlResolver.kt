package com.example.biliscanner.search

import com.example.biliscanner.parser.BvidUrlDetector
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 把BvidUrlDetector识别出的链接/BV号/av号统一解析成bvid，跳过标题/UP搜索直达目标视频。
 */
class VideoUrlResolver(private val baseUrl: String = "https://api.bilibili.com") {

    private val userAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36"

    fun resolve(detection: BvidUrlDetector.Detection): String? {
        return when (detection) {
            is BvidUrlDetector.Detection.Bvid -> detection.bvid
            is BvidUrlDetector.Detection.Aid -> resolveAid(detection.aid)
            is BvidUrlDetector.Detection.ShortLink -> resolveShortLink(detection.url)
        }
    }

    private fun resolveAid(aid: Long): String? {
        return fetchView("$baseUrl/x/web-interface/view?aid=$aid")
            ?.optString("bvid")?.takeIf { it.isNotBlank() }
    }

    /**
     * 直接命中链接/BV号后不需要搜索，但overlay结果条要展示标题/作者，
     * 用view接口按bvid查一次详情，拼成SearchResult（score固定100表示"直接命中"）。
     */
    fun fetchVideoInfo(bvid: String): com.example.biliscanner.data.SearchResult? {
        val data = fetchView("$baseUrl/x/web-interface/view?bvid=$bvid") ?: return null
        val owner = data.optJSONObject("owner")
        return com.example.biliscanner.data.SearchResult(
            title = data.optString("title"),
            author = owner?.optString("name") ?: "",
            bvid = data.optString("bvid"),
            aid = data.optLong("aid"),
            pic = "https:" + data.optString("pic"),
            play = data.optJSONObject("stat")?.optLong("view", 0) ?: 0,
            score = 100.0
        )
    }

    private fun fetchView(url: String): JSONObject? {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", userAgent)
            }
        } catch (e: Exception) {
            return null
        }

        return try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val data = JSONObject(body)
            if (data.optInt("code", -1) != 0) return null
            data.optJSONObject("data")
        } catch (e: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    /**
     * b23.tv是302跳转短链，不必读响应体，跟着Location头拿真实视频地址即可。
     */
    private fun resolveShortLink(url: String): String? {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", userAgent)
            }
        } catch (e: Exception) {
            return null
        }

        return try {
            val location = connection.getHeaderField("Location") ?: return null
            Regex("BV[0-9A-Za-z]{10}").find(location)?.value
        } catch (e: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }
}
