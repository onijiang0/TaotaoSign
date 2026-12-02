package com.mangi.taotaosign.task

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CoinRoundExecutionTest {
    @Test fun roundReportsRecordedFailureAfterBonusRecheck() = runBlocking {
        val failures = TaskFailureSummary()
        failures.record() // a prior step failed
        var rechecked = false
        try {
            CoinRoundExecution.run(query = { true }, recheck = { rechecked = true }, failures = failures)
            fail("step failure must reach the round result")
        } catch (_: IllegalStateException) { }
        assertTrue(rechecked)
    }

    @Test fun bonusFailureIsAlsoReported() = runBlocking {
        val failures = TaskFailureSummary()
        try {
            CoinRoundExecution.run(query = { true }, recheck = { failures.record() }, failures = failures)
            fail("bonus failure must reach the round result")
        } catch (_: IllegalStateException) { }
    }
    @Test fun failedQueryIsReportedAfterBonusRecheck() = runBlocking {
        val calls = mutableListOf<String>()
        try {
            CoinRoundExecution.run(query = { calls += "query"; false }, recheck = { calls += "bonus" })
            fail("failed query must not be reported as success")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("淘金币"))
        }
        assertEquals(listOf("query", "bonus"), calls)
    }

    @Test fun successfulQueryAndRecheckCompleteNormally() = runBlocking {
        val calls = mutableListOf<String>()
        CoinRoundExecution.run(query = { calls += "query"; true }, recheck = { calls += "bonus" })
        assertEquals(listOf("query", "bonus"), calls)
    }

    @Test fun cancellationDoesNotRunBonusOrBecomeFailure() = runBlocking {
        var checked = false
        try {
            CoinRoundExecution.run(query = { throw CancellationException("cancelled") }, recheck = { checked = true })
            fail("cancellation must propagate")
        } catch (_: CancellationException) { }
        assertEquals(false, checked)
    }
}
