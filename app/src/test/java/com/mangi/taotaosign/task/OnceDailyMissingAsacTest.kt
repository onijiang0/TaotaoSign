package com.mangi.taotaosign.task

import com.mangi.taotaosign.hook.AsacManager
import com.mangi.taotaosign.model.ModelFields
import com.mangi.taotaosign.model.ModelGroup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

class OnceDailyMissingAsacTest {
    private class SampleTask : ModelTask() {
        override fun getName() = "金币测试"
        override fun getGroup() = ModelGroup.COIN
        override fun getIcon() = ""
        override fun getFields() = ModelFields()
        override suspend fun runSuspend() { throw AssertionError("凭据缺失时不应执行任务") }
    }

    @Test fun earlierSuccessThenMissingAsacDoesNotMarkWholeRunComplete() = runBlocking {
        val credential = AsacManager::class.java.getDeclaredField("latestAsac").apply { isAccessible = true }
        val previous = credential.get(null)
        try {
            credential.set(null, "")
            val runner = CoroutineTaskRunner(emptyList())
            fun count(name: String): AtomicInteger = runner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(runner) as AtomicInteger
            count("successCount").incrementAndGet() // prior task completed
            val method = runner.javaClass.getDeclaredMethod("executeSingleTask", ModelTask::class.java, Int::class.javaPrimitiveType, Continuation::class.java).apply { isAccessible = true }
            suspendCoroutineUninterceptedOrReturn<Unit> { continuation -> method.invoke(runner, SampleTask(), 1, continuation) }
            assertEquals(1, count("successCount").get())
            assertEquals(0, count("skippedCount").get())
            assertEquals(1, count("failureCount").get())
            var marked = false
            OnceDailyCompletion.markIfComplete(true, false, count("failureCount").get(), count("cancelledCount").get()) { marked = true }
            assertFalse(marked)
        } finally { credential.set(null, previous) }
    }
}
