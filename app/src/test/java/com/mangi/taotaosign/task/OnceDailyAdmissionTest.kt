package com.mangi.taotaosign.task

import com.mangi.taotaosign.hook.AsacManager
import com.mangi.taotaosign.model.ModelFields
import com.mangi.taotaosign.model.ModelGroup
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

class OnceDailyAdmissionTest {
    private class SampleTask(private val allowed: Boolean) : ModelTask() {
        override fun getName() = "金币测试"
        override fun getGroup() = ModelGroup.COIN
        override fun getIcon() = ""
        override fun getFields() = ModelFields()
        override fun check() = allowed
        override suspend fun runSuspend() { throw AssertionError("任务不应启动") }
    }

    private fun count(runner: CoroutineTaskRunner, name: String): AtomicInteger =
        runner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(runner) as AtomicInteger

    private suspend fun execute(runner: CoroutineTaskRunner, task: ModelTask) {
        val method = runner.javaClass.getDeclaredMethod("executeSingleTask", ModelTask::class.java, Int::class.javaPrimitiveType, Continuation::class.java).apply { isAccessible = true }
        suspendCoroutineUninterceptedOrReturn<Unit> { method.invoke(runner, task, 1, it) }
    }

    private suspend fun verifyIncomplete(task: SampleTask) {
        val credential = AsacManager::class.java.getDeclaredField("latestAsac").apply { isAccessible = true }
        val previous = credential.get(null)
        try {
            credential.set(null, "test-credential")
            val runner = CoroutineTaskRunner(emptyList())
            count(runner, "successCount").incrementAndGet() // an earlier category completed
            execute(runner, task)
            assertEquals(0, count(runner, "skippedCount").get())
            assertEquals(1, count(runner, "failureCount").get())
            var marked = false
            OnceDailyCompletion.markIfComplete(true, false, count(runner, "failureCount").get(), count(runner, "cancelledCount").get()) { marked = true }
            assertFalse(marked)
        } finally { credential.set(null, previous) }
    }

    @Test fun unmetConditionDoesNotCompleteDailyRun() = runBlocking { verifyIncomplete(SampleTask(false)) }

    @Test fun alreadyRunningDoesNotQueueOrCompleteDailyRun() = runBlocking {
        val task = SampleTask(true)
        val lock = ModelTask::class.java.getDeclaredField("executionMutex").apply { isAccessible = true }.get(task) as Mutex
        lock.lock()
        try {
            kotlinx.coroutines.withTimeout(3000) { verifyIncomplete(task) }
        } finally { lock.unlock() }
    }
}
