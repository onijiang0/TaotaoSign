package com.mangi.taotaosign.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FakeJumpAuditStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun appendReadRecentNewestFirstAndSummarize() {
        val logFile = File(tempFolder.root, "fake_jump.log")

        FakeJumpAuditStore.append(
            FakeJumpAuditRecord(
                timestampMs = 1_700_000_001_000L,
                source = "TASK",
                mode = "FAKE_INTERCEPTED",
                board = "coin",
                taskTitle = "逛快手极速版\n领金币",
                target = "ksnebula://home?token=secretValue123",
                hookInstalled = true,
                intercepted = true,
                pausedDuringJump = false,
                fgBefore = "MainActivity",
                fgAfter = "MainActivity",
                stayMs = 4500L,
                outcome = "PASS"
            ),
            file = logFile
        )

        FakeJumpAuditStore.append(
            FakeJumpAuditRecord(
                timestampMs = 1_700_000_002_000L,
                source = "SELF_TEST",
                mode = "FAKE_SILENT",
                board = "test",
                taskTitle = "虚假跳转专项测试",
                target = "alipays://platformapi/startapp?appId=20000067",
                hookInstalled = false,
                intercepted = false,
                pausedDuringJump = true,
                fgBefore = "MainActivity",
                fgAfter = "ExternalActivity",
                stayMs = 1500L,
                outcome = "CHECK"
            ),
            file = logFile
        )

        val recent = FakeJumpAuditStore.readRecent(limit = 5, file = logFile)
        assertEquals(2, recent.size)
        // 最新记录在前
        assertTrue(recent[0].contains("source=SELF_TEST"))
        assertTrue(recent[0].contains("fgUnchanged=false"))
        assertTrue(recent[1].contains("source=TASK"))
        assertTrue(recent[1].contains("intercepted=true"))
        assertTrue(recent[1].contains("fgUnchanged=true"))

        // 脱敏：不能暴露换行或 query 参数
        assertFalse(recent[1].contains('\n'))
        assertFalse(recent[1].contains("secretValue123"))
        assertTrue(recent[1].contains("target=ksnebula://home"))

        val summary = FakeJumpAuditStore.summarize(file = logFile)
        assertEquals(2, summary.total)
        assertEquals(1, summary.interceptedCount)
        assertEquals(1, summary.fgUnchangedCount)
        assertNotNull(summary.lastLine)
        assertTrue(summary.lastLine!!.contains("source=SELF_TEST"))
    }

    @Test
    fun appendAutoTrimsWhenExceedingMaxBytes() {
        val logFile = File(tempFolder.root, "fake_jump_trim.log")
        for (i in 1..15) {
            FakeJumpAuditStore.append(
                FakeJumpAuditRecord(
                    timestampMs = 1_700_000_000_000L + i * 1000L,
                    source = "TASK",
                    mode = "FAKE_INTERCEPTED",
                    board = "farm",
                    taskTitle = "任务$i",
                    target = "cainiao://home",
                    hookInstalled = true,
                    intercepted = true,
                    pausedDuringJump = false,
                    fgBefore = "BrowserActivity",
                    fgAfter = "BrowserActivity",
                    stayMs = 4500L,
                    outcome = "PASS"
                ),
                file = logFile,
                maxBytes = 400L,
                keepLines = 3
            )
        }

        val lines = FakeJumpAuditStore.readRecent(limit = 20, file = logFile)
        assertEquals(3, lines.size)
        assertTrue(lines[0].contains("task=任务15"))
        assertTrue(lines[2].contains("task=任务13"))
    }
}
