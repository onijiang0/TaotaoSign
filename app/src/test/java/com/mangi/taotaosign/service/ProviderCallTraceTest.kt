package com.mangi.taotaosign.service

import org.junit.Assert.*
import org.junit.Test

class ProviderCallTraceTest {
    @Test fun forwardsResultAndReportsOnlyFixedStates() {
        val events = mutableListOf<String>()
        val result = ProviderCallTrace.run(true, { events.add(it) }) { "original" }
        assertEquals("original", result)
        assertEquals(listOf("call binder_non_null=true", "returned non_null=true"), events)
    }

    @Test fun reportsExceptionAndRethrowsSameFailure() {
        val events = mutableListOf<String>()
        val failure = IllegalStateException("sensitive payload")
        try {
            ProviderCallTrace.run(false, { events.add(it) }) { throw failure }
            fail("exception was swallowed")
        } catch (caught: IllegalStateException) {
            assertSame(failure, caught)
        }
        assertEquals(listOf("call binder_non_null=false", "threw"), events)
    }
}
