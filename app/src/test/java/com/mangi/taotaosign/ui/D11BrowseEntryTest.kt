package com.mangi.taotaosign.ui

import com.mangi.taotaosign.task.customTasks.CustomTask
import org.junit.Assert.*
import org.junit.Test

class D11BrowseEntryTest {
    @Test fun capturedFlexibleBrowseCanRunWithoutHardcodedTitle() {
        val row = D11ProgressList.parse("任务[动态名称] 进度 2/10 | ID=98765 | 入口=01234567-0123-0123-0123-0123456789ab | 类型=浏览").single()
        assertEquals("98765", row.taskId)
        assertEquals(CustomTask.D11_SINGLE_SELECTED, D11ProgressList.entry(row))
        assertTrue(D11ProgressList.canRun(row))
        assertFalse(D11ProgressList.canRun(row.copy(taskId = null)))
        assertFalse(D11ProgressList.canRun(row.copy(detail = "10/10")))
        assertFalse(D11ProgressList.canRun(row.copy(entryType = null)))
    }
    @org.junit.Test fun capturedIdAndTokenRemainSeparateFromProgress() {
        val row = D11ProgressList.parse("任务[好物沉浸看] 进度 4/10 | ID=123456 | 入口=01234567-0123-0123-0123-0123456789ab").single()
        org.junit.Assert.assertEquals("123456", row.taskId)
        org.junit.Assert.assertEquals("4/10", row.detail)
        org.junit.Assert.assertTrue(D11ProgressList.canRun(row))
    }
    private fun entry(title: String): CustomTask? {
        val method = D11ProgressList::class.java.methods.firstOrNull { it.name == "browseEntry" }
        assertNotNull("缺少双11浏览任务单项入口", method)
        return method!!.invoke(D11ProgressList, title) as CustomTask?
    }

    @Test fun knownBrowseTasksHaveSeparateEntries() {
        assertEquals("D11_SINGLE_GOODS", entry("好物沉浸看")?.name)
        assertEquals("D11_SINGLE_WANDER", entry("好物随心逛")?.name)
    }

    @Test fun unrelatedOrSimilarTitlesNeverGetAnExecutionEntry() {
        assertNull(entry("去蚂蚁森林收能量"))
        assertNull(entry("好物随心逛其他"))
        assertNull(entry(""))
    }

    @Test fun snapshotIsSeparateFromProgressAndMalformedSnapshotIsRejected() {
        val good = D11ProgressList.parse("任务[好物随心逛] 进度 3/10 | 入口=01234567-0123-0123-0123-0123456789ab").single()
        assertEquals("3/10", good.detail)
        assertEquals("01234567-0123-0123-0123-0123456789ab", good.token)
        val bad = D11ProgressList.parse("任务[好物随心逛] 进度 3/10 | 入口=invalid").single()
        assertNull(bad.token)
    }

    @Test fun completedOrUnknownProgressCannotBeStarted() {
        val method = D11ProgressList::class.java.methods.firstOrNull { it.name == "canRun" }
        assertNotNull("缺少任务完成状态检查", method)
        fun canRun(detail: String) = method!!.invoke(D11ProgressList, D11ProgressRow("task", "好物随心逛", detail, "01234567-0123-0123-0123-0123456789ab", "123456")) as Boolean
        assertTrue(canRun("3/10"))
        assertFalse(canRun("10/10"))
        assertFalse(canRun("未知/10"))
        assertFalse(D11ProgressList.canRun(D11ProgressRow("task", "好物随心逛", "3/10", "01234567-0123-0123-0123-0123456789ab")))
    }
}
