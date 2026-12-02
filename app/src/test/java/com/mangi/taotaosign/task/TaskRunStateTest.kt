package com.mangi.taotaosign.task

import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class TaskRunStateTest {
    @Test fun switchingAwayAndBackStillInvalidatesTheRunningAccount() {
        val users = com.mangi.taotaosign.util.maps.UserMap
        users.setCurrentUserId("alice")
        assertTrue(TaskRunState.tryStart("switch-back-test"))
        try {
            users.setCurrentUserId("bob")
            users.setCurrentUserId("alice")
            assertFalse(TaskRunState.allowsAccount("alice"))
        } finally {
            TaskRunState.finishRun("switch-back-test", false, "done")
            users.setCurrentUserId(null)
        }
    }
    @Test fun runningTaskRejectsStatusWritesAfterAccountSwitch() {
        val check = TaskRunState::class.java.declaredMethods.firstOrNull { it.name.startsWith("allowsAccount") }
        assertNotNull("task account binding missing", check)
        check!!.isAccessible = true
        com.mangi.taotaosign.util.maps.UserMap.setCurrentUserId("alice")
        try {
            assertTrue(TaskRunState.tryStart("account-test"))
            assertEquals(true, check.invoke(TaskRunState, "alice"))
            com.mangi.taotaosign.util.maps.UserMap.setCurrentUserId("bob")
            assertEquals(false, check.invoke(TaskRunState, "bob"))
        } finally {
            TaskRunState.finishRun("account-test", false, "done")
            com.mangi.taotaosign.util.maps.UserMap.setCurrentUserId(null)
        }
    }
    @org.junit.Test fun maintenanceRefusesWhileTaskIsRunning() {
        val method = TaskRunState::class.java.declaredMethods.firstOrNull { it.name.startsWith("runIfIdle") }
        org.junit.Assert.assertNotNull("missing atomic maintenance admission", method)
        method!!.isAccessible = true
        org.junit.Assert.assertTrue(TaskRunState.tryStart("maintenance-test"))
        try {
            var called = false
            val action: () -> Boolean = { called = true; true }
            org.junit.Assert.assertEquals(false, method.invoke(TaskRunState, action))
            org.junit.Assert.assertFalse(called)
        } finally { TaskRunState.finishRun("maintenance-test", true, "done") }
    }

    @org.junit.Test fun maintenanceHoldsAdmissionUntilFinished() {
        val method = TaskRunState::class.java.declaredMethods.firstOrNull { it.name.startsWith("runIfIdle") }
        org.junit.Assert.assertNotNull("missing atomic maintenance admission", method)
        method!!.isAccessible = true
        val action: () -> Boolean = { org.junit.Assert.assertFalse(TaskRunState.tryStart("concurrent")); true }
        org.junit.Assert.assertEquals(true, method.invoke(TaskRunState, action))
        org.junit.Assert.assertTrue(TaskRunState.tryStart("after-maintenance"))
        TaskRunState.finishRun("after-maintenance", true, "done")
    }
    @After fun releaseRun() {
        TaskRunState.activeRun()?.let { TaskRunState.finishRun(it, false, "test cleanup") }
    }

    @Test fun cancelledBeforeBodyRunsReleasesAdmission() {
        val cancelled = Job().apply { cancel() }
        var stopped = false
        val rejection = TaskRunState.startJob("MANUAL_TASKS", "Starting", onStopped = { stopped = true }) { cancelled }
        assertNotNull("A cancelled submission must not report started", rejection)
        assertTrue("Cancellation must be reported", stopped)
        assertFalse("Cancelled before launch must release the shared lock", TaskRunState.isRunning())
        assertTrue(TaskRunState.tryStart("ALL_TASKS"))
    }

    @Test fun runningJobRejectsOtherEntrypointsUntilCompletion() {
        val job = Job()
        assertNull(TaskRunState.startJob("MANUAL_TASKS", "Starting") { job })
        assertFalse(TaskRunState.tryStart("ALL_TASKS"))
        var submitted = false
        assertNotNull(TaskRunState.startJob("MANUAL_TASKS", "Again") {
            submitted = true
            Job()
        })
        assertFalse(submitted)
        job.complete()
        assertTrue(TaskRunState.tryStart("ALL_TASKS"))
    }

    @Test fun submissionExceptionReleasesAdmissionAndReturnsReason() {
        val reason = TaskRunState.startJob("MANUAL_TASKS", "Starting") {
            throw IllegalStateException("submission failed")
        }
        assertTrue(reason.orEmpty().contains("submission failed"))
        assertFalse(TaskRunState.isRunning())
    }

    @Test fun alreadyCompletedJobDoesNotLeaveRunningLock() {
        assertNull(TaskRunState.startJob("MANUAL_TASKS", "Starting") { Job().apply { complete() } })
        assertFalse(TaskRunState.isRunning())
    }

    @Test fun cancellationKeepsLockUntilCleanupFinishes() = runBlocking {
        val cleanup = CompletableDeferred<Unit>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { withContext(NonCancellable) { cleanup.await() } }
        }
        assertNull(TaskRunState.startJob("MANUAL_TASKS", "Starting") { job })
        job.cancel()
        try {
            assertFalse("Cleanup is still running", TaskRunState.tryStart("ALL_TASKS"))
        } finally {
            cleanup.complete(Unit)
            job.join()
        }
        assertTrue(TaskRunState.tryStart("ALL_TASKS"))
    }

    @Test fun rejectedDuplicateDoesNotHideRunningTask() {
        TaskRunState.set("COIN_TASK", "RUNNING", "Working")
        TaskRunState.setUnlessRunning("COIN_TASK", "COOLDOWN", "Already running")
        assertEquals("RUNNING", TaskRunState.snapshot()["COIN_TASK"]?.state)
        TaskRunState.setIfRunning("COIN_TASK", "FAILED", "Cancelled")
        assertEquals("FAILED", TaskRunState.snapshot()["COIN_TASK"]?.state)
    }

    @Test fun independentTaskCleanupKeepsAdmissionAfterCancellation() = runBlocking {
        val cleanup = CompletableDeferred<Unit>()
        val independent = CoroutineScope(SupervisorJob() + Dispatchers.Default).launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { withContext(NonCancellable) { cleanup.await() } }
        }
        val runner = launch(start = CoroutineStart.UNDISPATCHED) {
            awaitTaskCleanup(independent) { independent.cancel() }
        }
        assertNull(TaskRunState.startJob("ALL_TASKS", "Starting") { runner })
        runner.cancel()
        try {
            yield()
            assertFalse("Independent task cleanup must retain the lock", TaskRunState.tryStart("MANUAL_TASKS"))
        } finally {
            cleanup.complete(Unit)
            runner.join()
        }
        assertTrue(TaskRunState.tryStart("MANUAL_TASKS"))
    }
}
