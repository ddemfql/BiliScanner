package com.example.biliscanner.search

import com.example.biliscanner.data.SearchResult
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 对应 bilibili/api_search.py::search_bilibili()。
 * bilibili_api（search.py 用的异步库）在Android上无对应实现，
 * 故统一用本HTTP客户端取数据；search.py 的相似度排序逻辑由 FuzzyMatcher 承接。
 */
class BiliSearchClient(private val baseUrl: String = "https://api.bilibili.com") {

    /**
     * 对应 search_bilibili(keyword)。
     * 各类失败情形（网络异常/非200/非JSON/接口错误码）均对齐Python版返回空列表，不抛异常。
     */
    fun search(keyword: String): List<SearchResult> {
        val url = buildUrl(keyword)

        val connection = try {
            (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36"
                )
                setRequestProperty("Referer", "https://search.bilibili.com/")
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
                setRequestProperty("Connection", "keep-alive")
            }
        } catch (e: Exception) {
            return emptyList()
        }

        try {
            // B站风控：状态码非200（含412）视为异常，返回空列表
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                return emptyList()
            }

            val body = connection.inputStream.bufferedReader().use { it.readText() }

            val data = try {
                JSONObject(body)
            } catch (e: Exception) {
                return emptyList()
            }

            if (data.optInt("code", -1) != 0) {
                return emptyList()
            }

            val result = data.optJSONObject("data")?.optJSONArray("result") ?: return emptyList()

            val videos = mutableListOf<SearchResult>()
            val limit = minOf(result.length(), 10)

            for (i in 0 until limit) {
                val item = result.getJSONObject(i)

                videos.add(
                    SearchResult(
                        title = cleanHtml(item.optString("title")),
                        author = item.optString("author"),
                        bvid = item.optString("bvid"),
                        aid = item.optLong("aid"),
                        pic = "https:" + item.optString("pic"),
                        play = item.optLong("play", 0),
                        like = item.optLong("like", 0)
                    )
                )
            }

            return videos
        } catch (e: Exception) {
            return emptyList()
        } finally {
            connection.disconnect()
        }
    }

    private fun buildUrl(keyword: String): URL {
        val encodedKeyword = URLEncoder.encode(keyword, "UTF-8")
        return URL(
            "$baseUrl/x/web-interface/search/type" +
                "?search_type=video&keyword=$encodedKeyword&page=1&order=totalrank"
        )
    }

    /**
     * 对应 api_search.py::clean_html()
     */
    private fun cleanHtml(text: String): String {
        return text.replace(Regex("<.*?>"), "")
    }
}
