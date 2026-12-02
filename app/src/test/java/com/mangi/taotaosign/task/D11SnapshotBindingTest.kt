package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class D11SnapshotBindingTest {
    private fun binding(): Any {
        val cls = try { Class.forName("com.mangi.taotaosign.task.D11SnapshotBinding") }
        catch (_: ClassNotFoundException) { throw AssertionError("缺少任务快照绑定") }
        return cls.getConstructor().newInstance()
    }
    private fun issue(store: Any, account: String = "a", generation: Long = 1): String =
        store.javaClass.getMethod("issue", String::class.java, java.lang.Long.TYPE, String::class.java, String::class.java, java.lang.Long.TYPE)
            .invoke(store, account, generation, "好物随心逛", "delivery-1", 1000L) as String
    private fun consume(store: Any, token: String, account: String, generation: Long, title: String, now: Long): String? =
        store.javaClass.getMethod("consume", String::class.java, String::class.java, java.lang.Long.TYPE, String::class.java, java.lang.Long.TYPE)
            .invoke(store, token, account, generation, title, now) as String?

    @Test fun selectedIdIsReturnedOnlyOnceForMatchingAccountAndTitle() {
        val s = binding(); val t = issue(s)
        assertEquals("delivery-1", consume(s, t, "a", 1, "好物随心逛", 1001))
        assertNull(consume(s, t, "a", 1, "好物随心逛", 1002))
    }
    @Test fun switchedAccountOrGenerationNeverUsesSnapshot() {
        val s = binding(); val t = issue(s)
        assertNull(consume(s, t, "b", 1, "好物随心逛", 1001))
        val t2 = issue(s)
        assertNull(consume(s, t2, "a", 2, "好物随心逛", 1001))
    }
    @Test fun wrongTitleAndExpiredSnapshotAreRejected() {
        val s = binding(); val t = issue(s)
        assertNull(consume(s, t, "a", 1, "好物沉浸看", 1001))
        val t2 = issue(s)
        assertNull(consume(s, t2, "a", 1, "好物随心逛", 301001))
    }
    @Test fun concurrentClicksCanConsumeOnlyOnce() {
        val s = binding(); val t = issue(s)
        val gate = java.util.concurrent.CountDownLatch(1)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
        try {
            val tasks = (1..8).map { pool.submit<String?> { gate.await(); consume(s, t, "a", 1, "好物随心逛", 1001) } }
            gate.countDown()
            assertEquals(1, tasks.count { it.get() == "delivery-1" })
        } finally { pool.shutdownNow() }
    }
}
