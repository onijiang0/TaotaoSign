package com.mangi.taotaosign.task

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoinBusinessReceiptTest {
    @Test fun transportSuccessWithoutBusinessReceiptIsNotSuccess() {
        val method = CoinTask::class.java.getDeclaredMethod("isBizSuccess", String::class.java)
        method.isAccessible = true
        val response = """{"ret":["SUCCESS::调用成功"],"data":{}}"""
        assertFalse(method.invoke(CoinTask(), response) as Boolean)
    }

    @Test fun businessReceiptRejectsMissingMalformedAndContradictoryResponses() {
        assertFalse(BusinessReceipt.isConfirmed(""))
        assertFalse(BusinessReceipt.isConfirmed("not-json"))
        assertFalse(BusinessReceipt.isConfirmed("""{"ret":["SUCCESS::ok"],"data":{}}"""))
        assertFalse(BusinessReceipt.isConfirmed("""{"ret":["FAIL::denied"],"data":{"errorCode":"success"}}"""))
        assertFalse(BusinessReceipt.isConfirmed("""{"data":{"errorCode":"failed","isSuccess":true}}"""))
        assertFalse(BusinessReceipt.isConfirmed("""{"data":{"errorCode":"success","isSuccess":false}}"""))
    }

    @Test fun explicitBusinessSuccessIsAcceptedWithoutClaimingCredit() {
        assertTrue(BusinessReceipt.isConfirmed("""{"ret":["SUCCESS::ok"],"data":{"errorCode":"success"}}"""))
        assertTrue(BusinessReceipt.isConfirmed("""{"ret":["SUCCESS::ok"],"data":{"isSuccess":true}}"""))
    }

    @Test fun gatewayErrorsAndInvalidRetCannotBeOverriddenByBusinessSuccess() {
        assertFalse(BusinessReceipt.isConfirmed("""{"ret":["PARAM_INVALID::invalid"],"data":{"isSuccess":true}}"""))
        assertFalse(BusinessReceipt.isConfirmed("""{"ret":[],"data":{"errorCode":"success"}}"""))
        assertFalse(BusinessReceipt.isConfirmed("""{"ret":"SUCCESS","data":{"isSuccess":true}}"""))
        assertFalse(BusinessReceipt.isConfirmed("""{"ret":["SUCCESS::ok","PARAM_INVALID::invalid"],"data":{"isSuccess":true}}"""))
    }
}
