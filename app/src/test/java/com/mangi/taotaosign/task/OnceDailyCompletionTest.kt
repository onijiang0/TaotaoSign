package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class OnceDailyCompletionTest {
    private fun writesMarker(enabled: Boolean, sleeping: Boolean, failures: Int, cancellations: Int): Boolean {
        val type = try { Class.forName("com.mangi.taotaosign.task.OnceDailyCompletion") }
        catch (_: ClassNotFoundException) { throw AssertionError("每天一次完成标记判断尚未实现") }
        val method = type.getMethod("markIfComplete", Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Function0::class.java)
        var marked = false
        val mark: () -> Unit = { marked = true }
        method.invoke(type.getField("INSTANCE").get(null), enabled, sleeping, failures, cancellations, mark)
        return marked
    }

    @Test fun failurePreventsDailyCompletionMarker() = assertFalse(writesMarker(true, false, 1, 0))
    @Test fun timeoutOrCancellationPreventsDailyCompletionMarker() = assertFalse(writesMarker(true, false, 0, 1))
    @Test fun completedRunWritesDailyMarker() = assertTrue(writesMarker(true, false, 0, 0))
    @Test fun openCircuitPreventsDailyCompletionMarkerEvenWithoutCountedFailures() {
        val type = Class.forName("com.mangi.taotaosign.task.OnceDailyCompletion")
        val method = type.getMethod("markIfComplete", Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, Function0::class.java)
        var marked = false
        val mark: () -> Unit = { marked = true }
        method.invoke(type.getField("INSTANCE").get(null), true, false, 0, 0, true, mark)
        assertFalse(marked)
    }
    @Test fun disabledOrSleepingDoesNotWriteMarker() {
        assertFalse(writesMarker(false, false, 0, 0))
        assertFalse(writesMarker(true, true, 0, 0))
    }
}
