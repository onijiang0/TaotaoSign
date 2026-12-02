package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class TaskFailureSummaryTest {
    @Test fun recordedFailureIsReportedAfterOtherStepsFinish() {
        val summary = TaskFailureSummary()
        summary.record()
        summary.record()
        try {
            summary.throwIfFailed()
            fail("recorded failures must reach the scheduler")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("2"))
        }
    }

    @Test fun noRecordedFailuresCompleteNormally() {
        TaskFailureSummary().throwIfFailed()
    }

    @Test fun staleSelectionPropagatesSpecificFailureEvenWithOtherFailures() {
        val summary = TaskFailureSummary()
        summary.record()
        val method = summary.javaClass.methods.firstOrNull { it.name == "record" && it.parameterCount == 1 }
            ?: throw AssertionError("specific failure propagation is missing")
        method.invoke(summary, "D11_SNAPSHOT_STALE")
        try {
            summary.throwIfFailed()
            fail("stale task selection must reach the UI")
        } catch (e: IllegalStateException) {
            assertEquals("D11_SNAPSHOT_STALE", e.message)
        }
    }
}
