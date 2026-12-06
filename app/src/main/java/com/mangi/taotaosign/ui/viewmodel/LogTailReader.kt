package com.mangi.taotaosign.ui.viewmodel

import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

internal data class LogTailResult(
    val lines: List<String>,
    val fileSize: Long,
    val truncated: Boolean
)

/**
 * 轻量尾部日志读取器：仅在 IO 线程单次块读取最新尾部窗口并限制最大行数，
 * 避免全量扫描大文件或在主线程逐字节 readLine() 造成卡顿/ANR。
 */
internal object LogTailReader {
    const val DEFAULT_MAX_BYTES: Long = 512L * 1024L
    const val DEFAULT_MAX_LINES: Int = 3_000

    fun readTail(
        file: File,
        maxBytes: Long = DEFAULT_MAX_BYTES,
        maxLines: Int = DEFAULT_MAX_LINES
    ): LogTailResult {
        if (!file.exists() || !file.canRead()) {
            return LogTailResult(emptyList(), 0L, false)
        }
        RandomAccessFile(file, "r").use { raf ->
            val fileSize = raf.length()
            if (fileSize <= 0L) {
                return LogTailResult(emptyList(), 0L, false)
            }
            val startOffset = (fileSize - maxBytes).coerceAtLeast(0L)
            val bytesToRead = (fileSize - startOffset).toInt()
            val buffer = ByteArray(bytesToRead)
            raf.seek(startOffset)
            raf.readFully(buffer)

            var truncated = startOffset > 0L
            // 如果从文件中间开始读，跳过第一段可能截断的半行（以及可能的 UTF-8 截断字节）
            val sliceStart = if (startOffset > 0L) {
                val firstNewline = buffer.indexOf('\n'.code.toByte())
                if (firstNewline >= 0 && firstNewline + 1 < buffer.size) firstNewline + 1 else 0
            } else {
                0
            }

            val text = String(buffer, sliceStart, buffer.size - sliceStart, StandardCharsets.UTF_8)
            val rawLines = splitLines(text)
            val finalLines = if (rawLines.size > maxLines) {
                truncated = true
                rawLines.subList(rawLines.size - maxLines, rawLines.size).toList()
            } else {
                rawLines
            }
            return LogTailResult(finalLines, fileSize, truncated)
        }
    }

    fun readAppended(
        file: File,
        fromOffset: Long,
        maxBytes: Long = DEFAULT_MAX_BYTES
    ): Pair<String, Long>? {
        if (!file.exists() || !file.canRead()) return null
        RandomAccessFile(file, "r").use { raf ->
            val fileSize = raf.length()
            if (fileSize <= fromOffset) return null
            val delta = fileSize - fromOffset
            if (delta > maxBytes) return null
            val buffer = ByteArray(delta.toInt())
            raf.seek(fromOffset)
            raf.readFully(buffer)
            return String(buffer, StandardCharsets.UTF_8) to fileSize
        }
    }

    internal fun splitLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<String>()
        var start = 0
        val len = text.length
        for (i in 0 until len) {
            if (text[i] == '\n') {
                val end = if (i > start && text[i - 1] == '\r') i - 1 else i
                result.add(text.substring(start, end))
                start = i + 1
            }
        }
        if (start < len) {
            val end = if (text[len - 1] == '\r') len - 1 else len
            result.add(text.substring(start, end))
        }
        return result
    }
}
