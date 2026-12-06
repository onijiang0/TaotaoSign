package com.mangi.taotaosign.ui.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets

class LogTailReaderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun readsAllLinesWhenFileWithinLimit() {
        val file = tempFolder.newFile("small.log")
        file.writeText("06日 10:00:01 [CoinTask] line1\n06日 10:00:02 [FarmTask] line2\n", StandardCharsets.UTF_8)

        val result = LogTailReader.readTail(file, maxBytes = 4096, maxLines = 100)
        assertFalse(result.truncated)
        assertEquals(listOf("06日 10:00:01 [CoinTask] line1", "06日 10:00:02 [FarmTask] line2"), result.lines)
    }

    @Test
    fun truncatesToLatestLinesAndSkipsPartialFirstLineOnByteCap() {
        val file = tempFolder.newFile("large.log")
        val content = (1..200).joinToString("\n") { i -> "06日 10:00:%02d [CoinTask] 中文日志第%03d条".format(i % 60, i) } + "\n"
        file.writeText(content, StandardCharsets.UTF_8)

        val byBytes = LogTailReader.readTail(file, maxBytes = 512, maxLines = 1000)
        assertTrue(byBytes.truncated)
        assertTrue(byBytes.lines.isNotEmpty())
        assertTrue(byBytes.lines.first().startsWith("06日 "))
        assertTrue(byBytes.lines.last().endsWith("第200条"))

        val byLines = LogTailReader.readTail(file, maxBytes = 1024 * 1024, maxLines = 15)
        assertTrue(byLines.truncated)
        assertEquals(15, byLines.lines.size)
        assertTrue(byLines.lines.first().endsWith("第186条"))
        assertTrue(byLines.lines.last().endsWith("第200条"))
    }

    @Test
    fun readsIncrementalAppendCleanly() {
        val file = tempFolder.newFile("append.log")
        file.writeText("line1\n", StandardCharsets.UTF_8)
        val initial = LogTailReader.readTail(file)
        file.appendText("line2\nline3\n", StandardCharsets.UTF_8)

        val appended = LogTailReader.readAppended(file, initial.fileSize)
        assertTrue(appended != null)
        assertEquals(listOf("line2", "line3"), LogTailReader.splitLines(appended!!.first))
    }
}
