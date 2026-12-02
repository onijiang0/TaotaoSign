package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class CoinBonusDiagnosticsTest {
    private fun message(total: Int, matched: Int): String? {
        val type = try { Class.forName("com.mangi.taotaosign.task.CoinBonusDiagnostics") } catch (_: ClassNotFoundException) { null }
        assertNotNull("missing cumulative-reward query diagnostics", type)
        val instance = type!!.getField("INSTANCE").get(null)
        return type.getMethod("failureMessage", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            .invoke(instance, total, matched) as String?
    }

    @Test fun emptyListReportsQueryFailure() {
        assertTrue(message(0, 0)!!.contains("列表为空"))
    }

    @Test fun nonemptyListWithoutBonusReportsMissingBonus() {
        assertTrue(message(5, 0)!!.contains("未匹配到累计奖励项"))
    }

    @Test fun matchingBonusDoesNotReportFailure() {
        assertNull(message(5, 1))
    }
}
