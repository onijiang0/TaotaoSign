package com.mangi.taotaosign.ui

import org.junit.Assert.*
import org.junit.Test

class D11ProgressListTest {
    @Test fun staleSingleTaskNoticeIsAvailableOutsideScrollingList() {
        val method = D11ProgressList::class.java.methods.firstOrNull { it.name == "pinnedNotice" }
        assertNotNull("stale state needs a pinned notice", method)
        val text = "任务内容已变化，请刷新并重新选择；本次未执行任务。"
        assertEquals(text, method!!.invoke(D11ProgressList, text))
        assertNull(method.invoke(D11ProgressList, "任务[浏览] 进度 0/10"))
        assertNull(method.invoke(D11ProgressList, "正在查询双11任务状态…"))
    }
    @org.junit.Test fun unavailableReasonIsDisplayedAlongsideRealId() {
        val row = D11ProgressList.parse("任务[浏览] 进度 0/4 | ID=90023 | 原因=跳转链路尚未确认").single()
        org.junit.Assert.assertEquals("90023", row.taskId)
        org.junit.Assert.assertEquals("跳转链路尚未确认", row.reason)
        org.junit.Assert.assertFalse(D11ProgressList.canRun(row))
    }
    private fun rows(input: String): List<*> {
        val cls = try { Class.forName("com.mangi.taotaosign.ui.D11ProgressList") } catch (_: ClassNotFoundException) { null }
        assertNotNull("列表转换器应存在", cls)
        return cls!!.getMethod("parse", String::class.java).invoke(cls.getField("INSTANCE").get(null), input) as List<*>
    }
    private fun get(row: Any?, name: String): String = row!!.javaClass.getMethod(name).invoke(row) as String

    @Test fun separatesTaskAndRewardRowsWithoutClaimingCredit() {
        val input = "场景服务端 finishCount=8（原字段，含义待核实）；活动项 2 个\n任务[活动项1] 进度 2/3\n  第1档 门槛=5 状态=CURRENT_COMPLETE reachLimit=false\n任务[浏览会场] 进度 10/10"
        val rows = rows(input)
        assertEquals(4, rows.size)
        assertEquals("summary", get(rows[0], "getKind"))
        assertEquals("task", get(rows[1], "getKind"))
        assertEquals("2/3", get(rows[1], "getDetail"))
        assertEquals("tier", get(rows[2], "getKind"))
        assertTrue(get(rows[2], "getDetail").contains("CURRENT_COMPLETE"))
        assertEquals("浏览会场", get(rows[3], "getTitle"))
        assertFalse(rows.joinToString().contains("已到账"))
    }

    @Test fun emptyAndErrorMessagesRemainVisible() {
        assertTrue(rows("").isEmpty())
        val rows = rows("查询失败：空响应")
        assertEquals(1, rows.size)
        assertEquals("查询失败：空响应", get(rows[0], "getTitle"))
    }
}
