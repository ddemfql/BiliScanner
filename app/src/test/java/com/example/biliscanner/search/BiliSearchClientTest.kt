package com.example.biliscanner.search

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

/**
 * BiliSearchClient依赖org.json.JSONObject（Android SDK内的类，纯JVM上真实实现缺失），
 * 借用Robolectric跑，同时用JDK内置的com.sun.net.httpserver在本机起一个假的B站搜索接口，
 * 不依赖真实网络请求即可验证HTTP响应解析/异常处理逻辑。
 */
@RunWith(RobolectricTestRunner::class)
class BiliSearchClientTest {

    private lateinit var server: HttpServer
    private lateinit var baseUrl: String

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun respond(path: String, status: Int, body: String) {
        server.createContext(path) { exchange ->
            val bytes = body.toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    @Test
    fun search_parsesResultsFromValidResponse() {
        respond(
            "/x/web-interface/search/type",
            200,
            """
            {"code":0,"data":{"result":[
                {"title":"标题<em class=\"keyword\">测试</em>","author":"某UP","bvid":"BV1xx411c7mD","aid":123,"pic":"//i0.hdslb.com/x.jpg","play":1000,"like":50}
            ]}}
            """.trimIndent()
        )

        val client = BiliSearchClient(baseUrl)
        val results = client.search("测试")

        assertEquals(1, results.size)
        assertEquals("标题测试", results[0].title)
        assertEquals("某UP", results[0].author)
        assertEquals("BV1xx411c7mD", results[0].bvid)
        assertEquals("https://i0.hdslb.com/x.jpg", results[0].pic)
    }

    @Test
    fun search_nonZeroCode_returnsEmptyList() {
        respond("/x/web-interface/search/type", 200, """{"code":-412,"data":null}""")

        val results = BiliSearchClient(baseUrl).search("测试")

        assertTrue(results.isEmpty())
    }

    @Test
    fun search_non200Status_returnsEmptyList() {
        respond("/x/web-interface/search/type", 412, "blocked")

        val results = BiliSearchClient(baseUrl).search("测试")

        assertTrue(results.isEmpty())
    }

    @Test
    fun search_malformedJson_returnsEmptyList() {
        respond("/x/web-interface/search/type", 200, "not json at all")

        val results = BiliSearchClient(baseUrl).search("测试")

        assertTrue(results.isEmpty())
    }

    @Test
    fun search_missingResultArray_returnsEmptyList() {
        respond("/x/web-interface/search/type", 200, """{"code":0,"data":{}}""")

        val results = BiliSearchClient(baseUrl).search("测试")

        assertTrue(results.isEmpty())
    }

    @Test
    fun search_capsResultsAtTen() {
        val items = (1..15).joinToString(",") {
            """{"title":"标题$it","author":"作者$it","bvid":"BV$it","aid":$it,"pic":"//x.jpg","play":0,"like":0}"""
        }
        respond("/x/web-interface/search/type", 200, """{"code":0,"data":{"result":[$items]}}""")

        val results = BiliSearchClient(baseUrl).search("测试")

        assertEquals(10, results.size)
    }
}
