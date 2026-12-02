package com.mangi.taotaosign.hook.rpc.debug

import org.junit.Assert.*
import org.junit.Test

class CoinReadOnlyFieldsTest {
    private fun summarize(kind: String, response: String): String {
        val type = try {
            Class.forName("com.mangi.taotaosign.hook.rpc.debug.CoinReadOnlyFields")
        } catch (_: ClassNotFoundException) {
            fail("只读字段模式尚未实现")
            throw AssertionError()
        }
        return type.getMethod("summarize", String::class.java, String::class.java)
            .invoke(null, kind, response) as String
    }

    @Test fun summaryOnlyExposesNumericCoinAmount() {
        val out = summarize("balance", """{"ret":["SUCCESS::ok"],"data":{"model":{"coinAmount":"5518","token":"secret"}}}""")
        assertTrue(out.contains("5518"))
        assertFalse(out.contains("secret"))
        assertFalse(summarize("balance", """{"ret":["SUCCESS::ok"],"data":{"model":{"coinAmount":"5518 secret"}}}""").contains("5518 secret"))
    }

    @Test fun detailsExposeOnlyKnownNamesAmountsAndValidTimes() {
        val response = """{"ret":["SUCCESS::ok"],"data":{"userDetailList":[{"amount":50,"ruleCodeName":"淘金币签到","gmtCreate":"2026-11-01 10:20:00","id":123456789,"token":"secret"},{"amount":10,"ruleCodeName":"token secret 13812345678","gmtCreate":"leak secret"}]}}"""
        val out = summarize("details", response)
        assertTrue(out.contains("50"))
        assertTrue(out.contains("淘金币签到"))
        assertTrue(out.contains("2026-11-01 10:20:00"))
        assertFalse(out.contains("secret"))
        assertFalse(out.contains("13812345678"))
        assertFalse(out.contains("123456789"))
    }

    @Test fun malformedOrMissingFieldsAreNotReportedAsZero() {
        assertFalse(summarize("balance", "{}").contains("5518"))
        assertFalse(summarize("details", "not json").contains("+0"))
        assertFalse(summarize("other", "{} ").contains("5518"))
    }

    @Test fun failedResponseMustNotBeTreatedAsBalance() {
        val response = """{"ret":["FAIL_SYS::bad"],"data":{"model":{"coinAmount":"5518"}}}"""
        assertFalse(summarize("balance", response).contains("5518"))
    }
}
