package com.studykit.data.remote

import com.studykit.util.importer.ImportItem
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [DictDownloadReader] 的大小/完整性闸门单测（纯 JVM，不需要 Context / 网络）。
 *
 * 覆盖任务要求的五类：Content-Length 声明超限、流式超限、坏 zip、空 JSON、正常词表；
 * 另加解压后 JSON 超限与条目数超限，确保"防 zip 炸弹"不是只写在 KDoc 里。
 */
class DictDownloadReaderTest {

    private val validLine =
        """{"headWord":"book","content":{"word":{"content":{"trans":[{"tranCn":"n. 书"}]}}}}"""

    @Test
    fun `Content-Length 声明超限时在读流之前就拒绝`() {
        var readCalls = 0
        val input = object : InputStream() {
            override fun read(): Int {
                readCalls++
                return 'x'.code
            }
        }
        val error = assertThrows(DictRemoteException::class.java) {
            DictDownloadReader.readZip(
                input = input,
                contentLength = DictDownloadReader.MAX_ZIP_BYTES + 1,
            )
        }
        assertTrue("要带可读上限原因：${error.message}", error.message.orEmpty().contains("上限"))
        assertEquals("声明已超限就不该再读流", 0, readCalls)
    }

    @Test
    fun `没有 Content-Length 时流式超限会停止读取`() {
        val input = ByteArrayInputStream(ByteArray(4096))
        val error = assertThrows(DictRemoteException::class.java) {
            DictDownloadReader.readZip(
                input = input,
                contentLength = -1L,
                maxBytes = 1024L,
            )
        }
        assertTrue("要带可读上限原因：${error.message}", error.message.orEmpty().contains("上限"))
    }

    @Test
    fun `正常 zip 字节按原样读回`() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        assertEquals(
            bytes.toList(),
            DictDownloadReader.readZip(ByteArrayInputStream(bytes), contentLength = bytes.size.toLong()).toList(),
        )
    }

    @Test
    fun `坏 zip 给出可读错误`() {
        val error = assertThrows(DictRemoteException::class.java) {
            DictDownloadReader.extractFirstJson(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        }
        val message = error.message.orEmpty()
        assertTrue("要说明压缩包坏了/不是 zip：$message", message.contains("zip") || message.contains("压缩包"))
    }

    @Test
    fun `空 JSON 条目在解压阶段被拒绝`() {
        // 名字里只放一个空 JSON 条目：解出来是 0 字节，必须在解压阶段就报空
        val zip = zipOf("words.json" to ByteArray(0))
        val error = assertThrows(DictRemoteException::class.java) {
            DictDownloadReader.parseWordList(zip)
        }
        assertTrue("空 JSON 要给可读原因：${error.message}", error.message.orEmpty().contains("空"))
    }

    @Test
    fun `zip 里没有 json 条目时给出可读错误`() {
        val zip = zipOf("readme.txt" to "not a word list".toByteArray())
        val error = assertThrows(DictRemoteException::class.java) {
            DictDownloadReader.extractFirstJson(zip)
        }
        assertTrue("要说明没有词表 JSON：${error.message}", error.message.orEmpty().contains("没有找到词表 JSON"))
    }

    @Test
    fun `解压后的 JSON 超过上限时停止读取`() {
        val zip = zipOf("words.json" to ByteArray(4096) { 'a'.code.toByte() })
        val error = assertThrows(DictRemoteException::class.java) {
            DictDownloadReader.extractFirstJson(zip, maxJsonBytes = 1024)
        }
        assertTrue("要带可读上限原因：${error.message}", error.message.orEmpty().contains("上限"))
    }

    @Test
    fun `条目数超过上限时拒绝`() {
        val zip = zipOf(
            "a.txt" to byteArrayOf(1),
            "b.txt" to byteArrayOf(2),
            "words.json" to validLine.toByteArray(),
        )
        val error = assertThrows(DictRemoteException::class.java) {
            DictDownloadReader.extractFirstJson(zip, maxEntries = 2)
        }
        assertTrue("要说明条目数超限：${error.message}", error.message.orEmpty().contains("条目数"))
    }

    @Test
    fun `正常词表 zip 解析出至少一条有效词`() {
        val zip = zipOf("CET4luan_1.json" to validLine.toByteArray(Charsets.UTF_8))
        val plan = DictDownloadReader.parseWordList(zip)
        assertEquals(1, plan.items.size)
        val word = plan.items.single() as ImportItem.Word
        assertEquals("book", word.word)
        assertEquals("n. 书", word.meaning)
    }

    @Test
    fun `zip 能打开但一条有效词都没有时拒绝`() {
        val zip = zipOf("words.json" to """{"headWord":"","content":{}}""".toByteArray())
        val error = assertThrows(DictRemoteException::class.java) {
            DictDownloadReader.parseWordList(zip)
        }
        assertTrue(
            "要说明没有有效词：${error.message}",
            error.message.orEmpty().contains("没有一条可用"),
        )
    }

    @Test
    fun `生产上限是 8MB zip 与 8MB JSON 且条目数有界`() {
        assertEquals(8L * 1024 * 1024, DictDownloadReader.MAX_ZIP_BYTES)
        assertEquals(8 * 1024 * 1024, DictDownloadReader.MAX_JSON_BYTES)
        assertTrue(DictDownloadReader.MAX_ENTRIES in 1..1024)
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val sink = ByteArrayOutputStream()
        ZipOutputStream(sink).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return sink.toByteArray()
    }
}
