package com.lcurase.chips

import androidx.test.platform.app.InstrumentationRegistry
import com.lcurase.chips.server.MyHttpServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class ServerAssetTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val port = 18080
    private lateinit var server: MyHttpServer

    @Before
    fun setUp() {
        server = MyHttpServer(context, port)
        server.start()
        Thread.sleep(500)
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun globalCssReturns200WithCoreStyles() {
        val (code, body, contentType, cacheControl) = httpGet("http://127.0.0.1:$port/global.css")

        assertEquals(200, code)
        assertEquals("text/css", contentType)
        assertEquals("no-cache", cacheControl)

        assertTrue(".flex missing", body.contains(".flex"))
        assertTrue(".column missing", body.contains(".column"))
        assertTrue(".header missing", body.contains(".header"))
        assertTrue(".modal-overlay missing", body.contains(".modal-overlay"))
        assertTrue(".poker-buttons missing", body.contains(".poker-buttons"))
        assertTrue(".sidepot-box missing", body.contains(".sidepot-box"))
        assertTrue(".status-badge missing", body.contains(".status-badge"))
        assertTrue(".entry-btn missing", body.contains(".entry-btn"))
        assertTrue(".toast missing", body.contains(".toast"))
    }

    @Test
    fun commonJsReturns200WithCoreFunctions() {
        val (code, body, contentType, _) = httpGet("http://127.0.0.1:$port/common.js")

        assertEquals(200, code)
        assertEquals("application/javascript", contentType)

        assertTrue("showToast missing", body.contains("function showToast"))
        assertTrue("loadUsers missing", body.contains("function loadUsers"))
        assertTrue("updateUserAvatarDisplay missing", body.contains("function updateUserAvatarDisplay"))
        assertTrue("fetchAndRenderLogs missing", body.contains("function fetchAndRenderLogs"))
        assertTrue("serverUrl missing", body.contains("serverUrl"))
    }

    @Test
    fun indexHtmlReturns200WithEntryPageElements() {
        val (code, body, _, _) = httpGet("http://127.0.0.1:$port/")

        assertEquals(200, code)

        assertTrue("/global.css missing", body.contains("/global.css"))
        assertTrue("entry title missing", body.contains("选择模式"))
        assertTrue("points.html link missing", body.contains("points.html"))
        assertTrue("poker.html link missing", body.contains("poker.html"))
    }

    @Test
    fun pointsHtmlReturns200WithCoreElements() {
        val (code, body, _, _) = httpGet("http://127.0.0.1:$port/points.html")

        assertEquals(200, code)

        assertTrue("global.css link missing", body.contains("/global.css"))
        assertTrue("common.js link missing", body.contains("/common.js"))
        assertTrue("rank section missing", body.contains("积分排行"))
        assertTrue("borrow section missing", body.contains("借贷"))
        assertTrue("spend button missing", body.contains("支出"))
        assertTrue("reclaim button missing", body.contains("收回"))
    }

    @Test
    fun pokerHtmlReturns200WithCoreElements() {
        val (code, body, _, _) = httpGet("http://127.0.0.1:$port/poker.html")

        assertEquals(200, code)

        assertTrue("global.css link missing", body.contains("/global.css"))
        assertTrue("common.js link missing", body.contains("/common.js"))
        assertTrue("bet button missing", body.contains("下注"))
        assertTrue("allin button missing", body.contains("All-in"))
        assertTrue("settle button missing", body.contains("结算"))
        assertTrue("pot section missing", body.contains("底池总额"))
        assertTrue("pokerTable missing", body.contains("pokerTable"))
    }

    @Test
    fun globalCssSecondRequestReturnsSameContent() {
        val (code1, body1, _, _) = httpGet("http://127.0.0.1:$port/global.css")
        val (code2, body2, _, _) = httpGet("http://127.0.0.1:$port/global.css")

        assertEquals(200, code1)
        assertEquals(200, code2)
        assertEquals(body1, body2)
    }

    @Test
    fun nonexistentResourceReturns404() {
        val (code, _, _, _) = httpGet("http://127.0.0.1:$port/nonexistent-file.css")

        assertEquals(404, code)
    }

    // ==================== 辅助方法 ====================

    data class HttpResponse(
        val code: Int,
        val body: String,
        val contentType: String,
        val cacheControl: String
    )

    private fun httpGet(urlStr: String): HttpResponse {
        val url = URL(urlStr)
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 5000
        conn.readTimeout = 5000

        val code = conn.responseCode
        val contentType = conn.getHeaderField("Content-Type") ?: ""
        val cacheControl = conn.getHeaderField("Cache-Control") ?: ""

        val body = try {
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } catch (e: Exception) {
            BufferedReader(InputStreamReader(conn.errorStream)).use { it.readText() }
        }

        conn.disconnect()
        return HttpResponse(code, body, contentType, cacheControl)
    }
}
