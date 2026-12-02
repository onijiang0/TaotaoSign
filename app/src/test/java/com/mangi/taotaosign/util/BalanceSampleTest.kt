package com.mangi.taotaosign.util

import org.junit.Assert.*
import org.junit.Test

class BalanceSampleTest {
    private fun sample(message: String, enabled: Boolean = true, full: Boolean = true): List<String> {
        return BalanceSample.extract(message, enabled, full)
    }

    private val msg = """[SPY-RESP] mtop.coingame.town.task2 {"data":{"taskExt":{"totalCoin":"123"},"token":"secret123","phone":"13812345678"}}"""

    @Test fun capturesWhitelistedNumericFieldAndItsPath() {
        val out = sample(msg).joinToString(" ")
        assertTrue(out.contains("mtop.coingame.town.task2"))
        assertTrue(out.contains("data.taskExt.totalCoin=123"))
        assertFalse(out.contains("secret123"))
        assertFalse(out.contains("13812345678"))
    }

    @Test fun disabledOrIncompleteCaptureNeverProducesSample() {
        assertTrue(sample(msg, enabled = false).isEmpty())
        assertTrue(sample(msg, full = false).isEmpty())
        assertTrue(sample(msg.dropLast(1)).isEmpty())
        assertTrue(sample(msg.replace("[SPY-RESP]", "[SPY-REQ]")).isEmpty())
    }

    @Test fun neverCopiesUntrustedKeysOrSensitiveValues() {
        val input = """[SPY-RESP] mtop.coingame.bar {"data":{"amount":"not-a-number","userId":"12345678","deviceId":"99887766","totalCoin":"42"}}"""
        val out = sample(input).joinToString(" ")
        assertTrue(out.contains("data.totalCoin=42"))
        assertFalse(out.contains("12345678"))
        assertFalse(out.contains("99887766"))
        assertFalse(out.contains("not-a-number"))
    }

    @Test fun unrelatedApisAreIgnored() {
        assertTrue(sample("""[SPY-RESP] mtop.payment.example {"data":{"amount":500}}""").isEmpty())
    }
}
