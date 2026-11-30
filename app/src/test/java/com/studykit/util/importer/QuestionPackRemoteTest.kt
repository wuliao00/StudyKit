package com.studykit.util.importer

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * 题包在线下载（v3.5+）。
 *
 * 这一层只在真网络上跑得起来，而**失败路径**才是用户最容易撞上的：地址贴错、对方回登录页、
 * 文件是个安装包、服务器 404。所以起一个本机的极小 HTTP 服务（只用 `ServerSocket`，
 * 不依赖 `com.sun.net.httpserver` —— 它不在单测的编译类路径上），把这几条逐一钉住。
 *
 * 顺带钉住两件容易被"顺手改掉"的事：重定向要自己跟（`HttpURLConnection` 默认不跟跨协议），
 * BOM 要去掉（Windows 上存过的题包首行带 BOM，留着就匹配不到 `[阶段·学科·题型]` 前缀）。
 */
class QuestionPackRemoteTest {

    private lateinit var server: ServerSocket
    private var base: String = ""

    private val packText = "[初中·数学·单选] 1+1=?|1|2|3|4|B|等于 2。"

    /** 极简响应：本测试只关心状态码、Location、体积与正文 */
    private class Reply(
        val code: Int = 200,
        val body: ByteArray = ByteArray(0),
        val location: String? = null,
    )

    @Before
    fun setUp() {
        server = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        base = "http://127.0.0.1:${server.localPort}"
        thread(isDaemon = true, name = "tiny-http") {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                runCatching { serve(socket) }
                runCatching { socket.close() }
            }
        }
    }

    @After
    fun tearDown() {
        runCatching { server.close() }
    }

    private fun serve(socket: Socket) {
        val input = socket.getInputStream()
        val head = ByteArrayOutputStream()
        var matched = false
        while (!matched) {
            val b = input.read()
            if (b < 0) return
            head.write(b)
            matched = head.toString("ISO-8859-1").endsWith("\r\n\r\n")
        }
        val requestLine = head.toString("ISO-8859-1").lineSequence().firstOrNull().orEmpty()
        val path = requestLine.split(' ').getOrNull(1).orEmpty()
        val reply = respond(path)
        val out = BufferedOutputStream(socket.getOutputStream())
        val header = buildString {
            append("HTTP/1.1 ${reply.code} X\r\n")
            append("Content-Length: ${reply.body.size}\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Connection: close\r\n")
            reply.location?.let { append("Location: $it\r\n") }
            append("\r\n")
        }
        out.write(header.toByteArray(Charsets.ISO_8859_1))
        out.write(reply.body)
        out.flush()
    }

    private fun respond(path: String): Reply = when {
        path.startsWith("/pack.txt") -> Reply(body = packText.toByteArray(Charsets.UTF_8))
        path.startsWith("/bom.txt") -> Reply(
            body = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
                packText.toByteArray(Charsets.UTF_8),
        )
        path.startsWith("/page.html") -> Reply(
            body = "<!DOCTYPE html><html><body>请登录</body></html>".toByteArray(Charsets.UTF_8),
        )
        path.startsWith("/moved") -> Reply(code = 302, location = "/pack.txt")
        path.startsWith("/nested/start") -> Reply(code = 302, location = "pack.txt")
        path.startsWith("/nested/pack.txt") -> Reply(body = packText.toByteArray(Charsets.UTF_8))
        path.startsWith("/loop") -> Reply(code = 302, location = "/loop")
        path.startsWith("/missing") -> Reply(code = 404, body = "not found".toByteArray())
        path.startsWith("/huge") -> Reply(
            body = ByteArray(QuestionPackRemote.MAX_BYTES + 1024) { 'a'.code.toByte() },
        )
        else -> Reply(code = 404)
    }

    // 单测跑在本机明文服务上：只有测试传 allowCleartext / allowPrivateHost，
    // 生产路径（QuestionPackStore）不传，严格走 https + 公网主机。
    private fun fetch(url: String): String = QuestionPackRemote.fetchText(
        url,
        maxBytes = QuestionPackRemote.MAX_BYTES,
        allowCleartext = true,
        allowPrivateHost = true,
    )

    @Test
    fun 正常下载返回原文() {
        assertEquals(packText, fetch("$base/pack.txt"))
    }

    @Test
    fun 带BOM的文件会去掉BOM() {
        val text = fetch("$base/bom.txt")
        assertTrue("BOM 没去掉，首行会匹配不到前缀", text.startsWith("[初中·数学·单选]"))
    }

    @Test
    fun 跟随重定向() {
        assertEquals(packText, fetch("$base/moved"))
    }

    @Test
    fun 相对Location按当前目录解析() {
        // Location: pack.txt 相对 /nested/start → /nested/pack.txt
        assertEquals(packText, fetch("$base/nested/start"))
    }

    @Test
    fun 重定向循环有次数上限() {
        val error = runCatching { fetch("$base/loop") }.exceptionOrNull()
        assertTrue(error is QuestionPackRemoteException)
        assertTrue(
            "要明确说是跳转次数过多：${error?.message}",
            error?.message.orEmpty().contains("跳转次数过多"),
        )
    }

    @Test
    fun 生产默认拒绝本机目标_测试开关不会泄漏到默认参数() {
        // 只开 allowCleartext、不开 allowPrivateHost：127.0.0.1 仍必须被拒。
        val error = runCatching {
            QuestionPackRemote.fetchText("$base/pack.txt", allowCleartext = true)
        }.exceptionOrNull()
        assertTrue(error is QuestionPackRemoteException)
        assertTrue(
            "默认必须拒绝本机/内网：${error?.message}",
            error?.message.orEmpty().contains("公网"),
        )
    }

    @Test
    fun 重定向到明文被拒绝_即使测试开了明文开关() {
        // 公网 HTTPS 被 302 到 HTTP：这是中间人最常见的降级。即便 allowCleartext=true 也不许放行。
        val error = runCatching {
            QuestionPackRemote.resolveRedirectTarget(
                previousUrl = "https://example.com/pack.txt",
                location = "http://example.com/pack.txt",
                allowCleartext = true,
                allowPrivateHost = true,
            )
        }.exceptionOrNull()
        assertTrue(error is QuestionPackRemoteException)
        assertTrue(
            "要明确说是 HTTPS→HTTP 降级：${error?.message}",
            error?.message.orEmpty().contains("降级"),
        )
    }

    @Test
    fun 重定向到本机或私网被拒绝() {
        val targets = listOf(
            "https://localhost/pack.txt",
            "https://127.0.0.1/pack.txt",
            "https://127.9.9.9/pack.txt",
            "https://10.1.2.3/pack.txt",
            "https://172.20.0.1/pack.txt",
            "https://192.168.1.10/pack.txt",
            "https://100.64.1.1/pack.txt",
            "https://169.254.169.254/latest/meta-data",
            "https://[::1]/pack.txt",
            "https://[fe80::1]/pack.txt",
            "https://router.local/pack.txt",
            "https://printer.home.arpa/pack.txt",
        )
        for (target in targets) {
            val error = runCatching {
                QuestionPackRemote.resolveRedirectTarget(
                    previousUrl = "https://example.com/start.txt",
                    location = target,
                    allowCleartext = true,
                    allowPrivateHost = false,
                )
            }.exceptionOrNull()
            assertTrue("$target 应被拒绝，实际=$error", error is QuestionPackRemoteException)
            assertTrue(
                "$target 的提示要说明只能从公网下载：${error?.message}",
                error?.message.orEmpty().contains("公网"),
            )
        }
    }

    @Test
    fun 公网重定向通过校验() {
        assertEquals(
            "https://raw.githubusercontent.com/a/pack.txt",
            QuestionPackRemote.resolveRedirectTarget(
                previousUrl = "https://example.com/a",
                location = "https://raw.githubusercontent.com/a/pack.txt",
                allowCleartext = false,
                allowPrivateHost = false,
            ),
        )
    }

    @Test
    fun 内网主机判定是纯函数且覆盖常见保留段() {
        for (host in listOf(
            "localhost", "x.localhost", "127.0.0.1", "10.0.0.1", "172.16.0.1", "172.31.255.255",
            "192.168.0.1", "169.254.169.254", "100.64.0.1", "0.0.0.0", "224.0.0.1",
            "[::1]", "::1", "fe80::1", "fd00::1", "router.local", "home.arpa", "2130706433",
        )) {
            assertTrue("$host 应判为内网/本机", QuestionPackRemote.privateHostReason(host) != null)
        }
        for (host in listOf("example.com", "raw.githubusercontent.com", "8.8.8.8", "192.169.0.1", "172.32.0.1")) {
            assertNull("$host 不应被误判", QuestionPackRemote.privateHostReason(host))
        }
    }

    @Test
    fun 网页会被认出来并给出人话提示() {
        val error = runCatching { fetch("$base/page.html") }.exceptionOrNull()
        assertTrue(error is QuestionPackRemoteException)
        assertTrue(
            "提示里要说明「返回的是网页」：${error?.message}",
            error?.message.orEmpty().contains("网页"),
        )
    }

    @Test
    fun 找不到文件与超限都抛可读异常() {
        val notFound = runCatching { fetch("$base/missing") }.exceptionOrNull()
        assertTrue(notFound is QuestionPackRemoteException)
        assertTrue("应提示 404：${notFound?.message}", notFound?.message.orEmpty().contains("404"))

        val huge = runCatching { fetch("$base/huge") }.exceptionOrNull()
        assertTrue(huge is QuestionPackRemoteException)
        assertTrue("应提示文件过大：${huge?.message}", huge?.message.orEmpty().contains("2 MB"))
    }

    // ── 地址归一（纯函数） ────────────────────────────────────────────────

    @Test
    fun 地址归一_补协议与去空白() {
        assertEquals("https://example.com/a.txt", QuestionPackRemote.normalizeUrl("  example.com/a.txt "))
        assertEquals("https://example.com/a.txt", QuestionPackRemote.normalizeUrl("//example.com/a.txt"))
        assertEquals("http://example.com/a.txt", QuestionPackRemote.normalizeUrl("http://example.com/a.txt"))
        assertEquals("https://example.com/a.txt", QuestionPackRemote.normalizeUrl("\"https://example.com/a.txt\""))
    }

    @Test
    fun 地址归一_认不出来就给null() {
        assertNull(QuestionPackRemote.normalizeUrl("   "))
        assertNull(QuestionPackRemote.normalizeUrl("file:///sdcard/pack.txt"))
        assertNull(QuestionPackRemote.normalizeUrl("javascript:alert(1)"))
    }

    @Test
    fun html判定不误伤题包() {
        assertTrue(QuestionPackRemote.looksLikeHtml("<!doctype html><html>"))
        assertTrue(QuestionPackRemote.looksLikeHtml("<html><body>x</body></html>"))
        assertFalse(QuestionPackRemote.looksLikeHtml(packText))
        assertFalse(QuestionPackRemote.looksLikeHtml("[小学·数学·判断] 0 是偶数。|正确|能被 2 整除"))
    }

    @Test
    fun 空地址直接报错而不是发请求() {
        try {
            fetch("")
            fail("空地址应该抛异常")
        } catch (e: QuestionPackRemoteException) {
            assertTrue(e.message.orEmpty().contains("地址"))
        }
    }

    /**
     * 生产路径只收 https：应用只给网易词库那一个域名放行明文，其它 http 会被系统拦在 socket 层，
     * 用户看到的是英文的系统错误。这里钉住"提前给一句能照做的提示"。
     */
    @Test
    fun 明文http在默认路径上被提前拦下并说明原因() {
        val error = runCatching { QuestionPackRemote.fetchText("http://example.com/pack.txt") }
            .exceptionOrNull()
        assertTrue(error is QuestionPackRemoteException)
        assertTrue("提示里要说明只支持 https：${error?.message}", error?.message.orEmpty().contains("https"))
        assertTrue("提示里要给出出路：${error?.message}", error?.message.orEmpty().contains("换一个 https"))
    }
}
