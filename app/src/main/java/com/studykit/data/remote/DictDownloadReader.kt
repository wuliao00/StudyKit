package com.studykit.data.remote

import com.studykit.util.importer.DictBookParser
import com.studykit.util.importer.ImportPlan
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * 词表下载的**大小/结构闸门**（从 [DictRemote] 抽出来，纯 JVM 可测）。
 *
 * 旧实现把网络流直接倒进 ByteArrayOutputStream、再用 `zip.reader().readText()` 一次性读完：
 * 服务端给多大就吃多大，一个坏包/超大包可以先把内存打满。现在三层上限都在**边读边数**：
 *
 * - zip 压缩包 [MAX_ZIP_BYTES]（Content-Length 已声明超限时连流都不读）；
 * - 解压后的词表 JSON [MAX_JSON_BYTES]（防 zip 炸弹，按解压后的实际字节计数）；
 * - zip 条目数 [MAX_ENTRIES]（防大量空条目拖时间）。
 *
 * 解析出来的词表还必须**至少有一条有效词**：zip 能打开、JSON 能解析但一条词都没有，
 * 是"地址贴成了别的东西"的典型形状，不能当成一次成功下载。
 */
internal object DictDownloadReader {

    /** 词表 zip 上限：实测最大约 800KB；8MB 已给足余量，同时挡住整本词典/安装包 */
    const val MAX_ZIP_BYTES: Long = 8L * 1024 * 1024

    /** 解压后的词表 JSON 上限：与 zip 同量级，防高压缩比炸弹 */
    const val MAX_JSON_BYTES: Int = 8 * 1024 * 1024

    /** 单个 zip 的条目数上限：正常词表恰好一个 `<id>.json` */
    const val MAX_ENTRIES: Int = 64

    /** 在线目录 bookLists.txt 的上限：实测约 68KB，2MB 足够 */
    const val MAX_CATALOGUE_BYTES: Long = 2L * 1024 * 1024

    private const val CHUNK_BYTES = 8 * 1024

    /**
     * 流式读 zip 字节并计数。
     *
     * @param contentLength 服务端声明的长度；>0 时先做一次"声明即超限"的拒绝，
     *   避免明知超大还先把流读一遍。≤0 = 未知，靠流式计数兜底。
     */
    fun readZip(
        input: InputStream,
        contentLength: Long,
        maxBytes: Long = MAX_ZIP_BYTES,
        onProgress: (Float) -> Unit = {},
    ): ByteArray = readBytesCapped(
        input = input,
        contentLength = contentLength,
        maxBytes = maxBytes,
        label = "词表压缩包",
        onProgress = onProgress,
    )

    /** 读文本条目（目录/JSON）并卡上限；不把未知长度响应当成可无限读 */
    fun readText(
        input: InputStream,
        contentLength: Long,
        maxBytes: Long = MAX_CATALOGUE_BYTES,
    ): String = decodeUtf8(
        readBytesCapped(input, contentLength, maxBytes, label = "文本响应"),
    )

    /**
     * 取 zip 里第一个 `.json` 条目并解析成导入计划。
     *
     * @throws DictRemoteException 压缩包不是 zip、条目超限、JSON 解压后超限、
     *   或解析结果一条有效词都没有（错误信息都带"上限/空/没有"这类可读原因）。
     */
    fun parseWordList(
        zipBytes: ByteArray,
        maxJsonBytes: Int = MAX_JSON_BYTES,
        maxEntries: Int = MAX_ENTRIES,
    ): ImportPlan {
        val json = extractFirstJson(zipBytes, maxJsonBytes, maxEntries)
        val plan = try {
            DictBookParser.parseNdjson(json)
        } catch (error: Exception) {
            throw DictRemoteException(
                "词表 JSON 解析失败：${error.message ?: error.javaClass.simpleName}",
                error,
            )
        }
        if (plan.items.isEmpty()) {
            throw DictRemoteException("词表里没有一条可用的词（zip 能打开，但内容不是本应用的词表格式）")
        }
        return plan
    }

    /** 取第一个 .json 条目；条目数与解压后大小都受控 */
    fun extractFirstJson(
        zipBytes: ByteArray,
        maxJsonBytes: Int = MAX_JSON_BYTES,
        maxEntries: Int = MAX_ENTRIES,
    ): String {
        var sawEntry = false
        try {
            ByteArrayInputStream(zipBytes).use { bytes ->
                ZipInputStream(BufferedInputStream(bytes)).use { zip ->
                    var entries = 0
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        sawEntry = true
                        entries++
                        if (entries > maxEntries) {
                            throw DictRemoteException("词表压缩包条目数超过 $maxEntries 上限，已拒绝")
                        }
                        if (!entry.isDirectory && entry.name.endsWith(".json", ignoreCase = true)) {
                            return readTextCapped(zip, maxJsonBytes, label = "词表 JSON")
                        }
                    }
                }
            }
        } catch (error: DictRemoteException) {
            throw error
        } catch (error: Exception) {
            throw DictRemoteException(
                "词表压缩包解不开（不是有效 zip 或已损坏）：${error.message ?: error.javaClass.simpleName}",
                error,
            )
        }
        if (!sawEntry) {
            throw DictRemoteException("词表压缩包是空的或不是有效 zip")
        }
        throw DictRemoteException("压缩包里没有找到词表 JSON")
    }

    private fun readBytesCapped(
        input: InputStream,
        contentLength: Long,
        maxBytes: Long,
        label: String,
        onProgress: (Float) -> Unit = {},
    ): ByteArray {
        if (contentLength > maxBytes) {
            throw DictRemoteException(
                "$label 声明 $contentLength 字节，超过 ${sizeText(maxBytes)} 上限，已拒绝下载",
            )
        }
        val sink = ByteArrayOutputStream()
        val buffer = ByteArray(CHUNK_BYTES)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            total += read
            if (total > maxBytes) {
                throw DictRemoteException(
                    "$label 超过 ${sizeText(maxBytes)} 上限，已停止读取（坏包或过大响应）",
                )
            }
            sink.write(buffer, 0, read)
            if (contentLength > 0) {
                onProgress((total.toFloat() / contentLength).coerceIn(0f, 1f))
            }
        }
        if (total == 0L) {
            throw DictRemoteException("$label 是空的")
        }
        return sink.toByteArray()
    }

    private fun readTextCapped(input: InputStream, maxBytes: Int, label: String): String =
        decodeUtf8(readBytesCapped(input, contentLength = -1L, maxBytes = maxBytes.toLong(), label = label))

    private fun decodeUtf8(bytes: ByteArray): String {
        val offset = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            3
        } else {
            0
        }
        return String(bytes, offset, bytes.size - offset, Charsets.UTF_8)
    }

    /** 错误文案里给人看的体积；测试用的小上限也不会显示成 "0MB" */
    private fun sizeText(bytes: Long): String =
        if (bytes >= 1024L * 1024L) "${bytes / (1024L * 1024L)}MB" else "${bytes}B"
}
