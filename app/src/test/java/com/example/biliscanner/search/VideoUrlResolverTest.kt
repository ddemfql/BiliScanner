package com.example.biliscanner.search

import com.example.biliscanner.parser.BvidUrlDetector
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

/**
 * VideoUrlResolver依赖org.json.JSONObject，同BiliSearchClientTest借用Robolectric+本机假接口。
 */
@RunWith(RobolectricTestRunner::class)
class VideoUrlResolverTest {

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
    fun resolve_bvidDetection_returnsBvidDirectly() {
        val resolver = VideoUrlResolver(baseUrl)

        val result = resolver.resolve(BvidUrlDetector.Detection.Bvid("BV1xx411c7mD"))

        assertEquals("BV1xx411c7mD", result)
    }

    @Test
    fun resolve_aidDetection_looksUpBvidViaViewApi() {
        respond("/x/web-interface/view", 200, """{"code":0,"data":{"bvid":"BV1yy411c7mD"}}""")

        val result = VideoUrlResolver(baseUrl).resolve(BvidUrlDetector.Detection.Aid(170001L))

        assertEquals("BV1yy411c7mD", result)
    }

    @Test
    fun resolve_aidDetection_apiError_returnsNull() {
        respond("/x/web-interface/view", 200, """{"code":-1,"data":null}""")

        val result = VideoUrlResolver(baseUrl).resolve(BvidUrlDetector.Detection.Aid(170001L))

        assertNull(result)
    }

    @Test
    fun fetchVideoInfo_parsesTitleAuthorAndScore() {
        respond(
            "/x/web-interface/view",
            200,
            """{"code":0,"data":{"title":"测试标题","aid":123,"bvid":"BV1xx411c7mD","pic":"//x.jpg",
                "owner":{"name":"测试UP"},"stat":{"view":9999}}}"""
        )

        val info = VideoUrlResolver(baseUrl).fetchVideoInfo("BV1xx411c7mD")

        assertEquals("测试标题", info?.title)
        assertEquals("测试UP", info?.author)
        assertEquals(9999L, info?.play)
        assertEquals(100.0, info?.score)
    }

    @Test
    fun fetchVideoInfo_non200Status_returnsNull() {
        respond("/x/web-interface/view", 404, "not found")

        val info = VideoUrlResolver(baseUrl).fetchVideoInfo("BV1xx411c7mD")

        assertNull(info)
    }

    @Test
    fun resolve_shortLinkDetection_followsRedirectLocationHeader() {
        server.createContext("/s/abc123") { exchange ->
            exchange.responseHeaders.add("Location", "https://www.bilibili.com/video/BV1zz411c7mD")
            exchange.sendResponseHeaders(302, -1)
            exchange.responseBody.close()
        }

        val result = VideoUrlResolver(baseUrl)
            .resolve(BvidUrlDetector.Detection.ShortLink("$baseUrl/s/abc123"))

        assertEquals("BV1zz411c7mD", result)
    }
}
