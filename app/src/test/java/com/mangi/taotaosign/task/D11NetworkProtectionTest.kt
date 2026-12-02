package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class D11NetworkProtectionTest {
    @Test fun nextRoundRequiresConfirmedProgress() {
        val method = D11Diagnostics::class.java.declaredMethods.firstOrNull { it.name.startsWith("canContinueAfterSettlement") }
        assertNotNull("missing settlement progress guard", method)
        method!!.isAccessible = true
        fun canContinue(before: Int?, after: Int?) = method.invoke(D11Diagnostics, before, after) as Boolean
        assertFalse(canContinue(1, null))
        assertFalse(canContinue(1, 1))
        assertFalse(canContinue(null, 2))
        assertTrue(canContinue(1, 2))
    }
    @Test fun startMustStopUnlessBusinessSuccessIsConfirmed() {
        val method = D11Diagnostics::class.java.declaredMethods.firstOrNull { it.name.startsWith("shouldStopOnStartError") }
        assertNotNull("missing start error protection", method)
        method!!.isAccessible = true
        fun stops(value: String) = method.invoke(D11Diagnostics, value) as Boolean
        assertTrue(stops("{\"ret\":[\"SUCCESS::OK\"],\"data\":{\"errorCode\":\"task_not_complete\"}}"))
        assertTrue(stops("{\"ret\":[\"FAIL_SYS_ERROR::failed\"]}"))
        assertFalse(stops("{\"ret\":[\"SUCCESS::OK\"],\"data\":{\"errorCode\":\"success\"}}"))
        assertTrue(stops("{\"ret\":[\"SUCCESS::OK\"],\"data\":{}}"))
        assertTrue(stops("not-json"))
        assertTrue(stops("null"))
    }

    @Test fun missingResponseMustStopCurrentScene() {
        val method = D11Diagnostics::class.java.declaredMethods.firstOrNull { it.name.startsWith("shouldStopOnMissingResponse") }
        assertNotNull("missing network protection", method)
        method!!.isAccessible = true
        assertTrue(method.invoke(D11Diagnostics, " null ") as Boolean)
        assertTrue(method.invoke(D11Diagnostics, "") as Boolean)
        assertFalse(method.invoke(D11Diagnostics, "{\"ret\":[\"SUCCESS\"]}") as Boolean)
    }
}
