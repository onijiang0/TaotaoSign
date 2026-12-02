package com.mangi.taotaosign.hook.rpc.debug

import org.junit.Assert.*
import org.junit.Test

class CoinSensitiveCaptureGuardTest {
    @Test fun suppressesTargetResponsesAcrossThreadsUntilProcessRestart() {
        val guard = try {
            Class.forName("com.mangi.taotaosign.hook.rpc.debug.CoinSensitiveCaptureGuard")
        } catch (_: ClassNotFoundException) {
            fail("只读查询的响应日志保护尚未实现")
            throw AssertionError()
        }
        val enter = guard.getMethod("enter")
        val leave = guard.getMethod("leave")
        val suppress = guard.getMethod("shouldSuppress", String::class.java)
        val target = "[SPY-RESP] mtop.coingame.town.coin.bill.summary {secret}"
        assertFalse(suppress.invoke(null, target) as Boolean)
        enter.invoke(null)
        try {
            assertTrue(suppress.invoke(null, target) as Boolean)
            assertFalse(suppress.invoke(null, "[SPY-REQ] example") as Boolean)
            var otherThreadSuppressed = false
            val thread = Thread { otherThreadSuppressed = suppress.invoke(null, target) as Boolean }
            thread.start()
            thread.join()
            assertTrue(otherThreadSuppressed)
        } finally {
            leave.invoke(null)
        }
        assertTrue(suppress.invoke(null, target) as Boolean)
        assertFalse(suppress.invoke(null, "[SPY-RESP] unrelated {secret}") as Boolean)
    }
}
