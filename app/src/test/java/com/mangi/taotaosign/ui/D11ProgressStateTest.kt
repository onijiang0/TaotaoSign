package com.mangi.taotaosign.ui

import org.junit.Assert.*
import org.junit.Test

class D11ProgressStateTest {
    private fun state(): Any {
        val cls = try { Class.forName("com.mangi.taotaosign.ui.D11ProgressState") } catch (_: ClassNotFoundException) { null }
        assertNotNull("查询状态应存在", cls)
        return cls!!.getConstructor().newInstance()
    }
    private fun invoke(target: Any, method: String, vararg args: String): Any? =
        target.javaClass.getMethod(method, *Array(args.size) { String::class.java }).invoke(target, *args)

    @Test fun pendingRequestDisablesRepeatAndAcceptsOnlyMatchingReply() {
        val state = state()
        assertEquals(true, invoke(state, "begin", "a"))
        assertEquals(false, invoke(state, "begin", "b"))
        assertEquals(false, invoke(state, "complete", "b", "过期结果"))
        assertEquals(true, invoke(state, "complete", "a", "任务 2/10"))
        assertEquals("任务 2/10", state.javaClass.getMethod("getMessage").invoke(state))
        assertEquals(true, invoke(state, "begin", "c"))
    }

    @Test fun timeoutClearsLoadingAndIgnoresLateReply() {
        val state = state()
        invoke(state, "begin", "a")
        assertEquals(true, invoke(state, "complete", "a", "查询超时"))
        assertEquals(false, invoke(state, "complete", "a", "过期结果"))
        assertEquals("查询超时", state.javaClass.getMethod("getMessage").invoke(state))
    }

    @Test fun submittedSingleInvalidatesOldListAndStaleReplyRequiresRefresh() {
        val state = D11ProgressState()
        state.begin("q")
        state.complete("q", "old task and token")
        submitted(state, "D11_SINGLE_WANDER", 100L)
        assertFalse(state.message.contains("old task"))
        assertFalse(observe(state, "D11_SINGLE_WANDER", "FAILED", "Failed: D11_SNAPSHOT_STALE", 99L))
        assertTrue(observe(state, "D11_SINGLE_WANDER", "FAILED", "Failed: D11_SNAPSHOT_STALE", 101L))
        assertTrue(state.message.contains("刷新"))
        assertTrue(state.message.contains("重新选择"))
    }

    @Test fun unrelatedOrOrdinaryFailureDoesNotReportChangedTask() {
        val state = D11ProgressState()
        submitted(state, "D11_SINGLE_WANDER", 100L)
        assertFalse(observe(state, "D11_SINGLE_GOODS", "FAILED", "Failed: D11_SNAPSHOT_STALE", 101L))
        assertFalse(observe(state, "D11_SINGLE_WANDER", "FAILED", "network error", 102L))
        assertFalse(state.message.contains("任务信息已变化"))
    }

    @Test fun inFlightQueryCannotRestoreInvalidatedSnapshot() {
        val state = D11ProgressState()
        state.begin("q")
        submitted(state, "D11_SINGLE_WANDER", 100L)
        assertFalse(state.complete("q", "old task and token"))
        assertFalse(state.message.contains("old task"))
    }

    @Test fun intermediateIdleDoesNotDiscardStaleResult() {
        val state = D11ProgressState()
        submitted(state, "D11_SINGLE_SELECTED", 100L)
        assertFalse(observe(state, "D11_SINGLE_SELECTED", "IDLE", "", 101L))
        assertTrue(observe(state, "D11_SINGLE_SELECTED", "FAILED", "Failed: D11_SNAPSHOT_STALE", 102L))
        assertTrue(state.message.contains("刷新"))
    }

    @Test fun refreshedQueryIsNotOverwrittenByOldSingleFailure() {
        val state = D11ProgressState()
        submitted(state, "D11_SINGLE_SELECTED", 100L)
        assertTrue(state.begin("new-query"))
        assertFalse(observe(state, "D11_SINGLE_SELECTED", "FAILED", "Failed: D11_SNAPSHOT_STALE", 102L))
        assertTrue(state.complete("new-query", "fresh result"))
        assertEquals("fresh result", state.message)
    }

    @Test fun rejectedSubmissionStaysVisibleAndDoesNotEraseNewQuery() {
        val state = D11ProgressState()
        submitted(state, "D11_SINGLE_SELECTED", 100L)
        val method = state.javaClass.methods.firstOrNull { it.name == "singleStartFailed" }
        assertNotNull("submission failure needs persistent feedback", method)
        method!!.invoke(state, "D11_SINGLE_SELECTED", "宿主未响应")
        assertTrue(state.message.contains("宿主未响应"))
        assertTrue(state.begin("fresh"))
        method.invoke(state, "D11_SINGLE_SELECTED", "旧错误")
        assertTrue(state.complete("fresh", "新列表"))
        assertEquals("新列表", state.message)
    }

    private fun submitted(state: D11ProgressState, id: String, time: Long) {
        val method = state.javaClass.methods.firstOrNull { it.name == "singleSubmitted" }
            ?: throw AssertionError("single submission invalidation is missing")
        method.invoke(state, id, time)
    }

    private fun observe(state: D11ProgressState, id: String, status: String, message: String, time: Long): Boolean {
        val method = state.javaClass.methods.firstOrNull { it.name == "observeSingleStatus" }
            ?: throw AssertionError("single result observation is missing")
        return method.invoke(state, id, status, message, time) as Boolean
    }
}
