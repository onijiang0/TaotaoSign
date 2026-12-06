package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class CoinResponseDiagnosticsTest {
    private fun inspect(response: String, parsed: Int = 0): String {
        val type = try { Class.forName("com.mangi.taotaosign.task.CoinResponseDiagnostics") } catch (_: ClassNotFoundException) { null }
        assertNotNull("response diagnostics must classify the response", type)
        return type!!.getMethod("describe", String::class.java, Int::class.javaPrimitiveType)
            .invoke(type.getField("INSTANCE").get(null), response, parsed) as String
    }

    @Test fun distinguishesTransportAndBusinessErrorsFromEmptyData() {
        assertTrue(inspect(" ").contains("无响应"))
        assertTrue(inspect("null").contains("无响应"))
        assertTrue(inspect("{\"ret\":[\"FAIL_SYS_ERROR::secret\"],\"data\":{}}").contains("接口报错"))
        assertTrue(inspect("{\"ret\":[\"SUCCESS::ok\"],\"data\":{\"errorCode\":\"denied\"}}").contains("业务报错"))
        assertTrue(inspect("{\"ret\":[\"SUCCESS::ok\"],\"data\":null}").contains("数据为空"))
    }

    @Test fun distinguishesEmptyModelFromUnrecognizedShape() {
        assertTrue(inspect("{\"data\":{\"model\":[]}}").contains("列表为空"))
        assertTrue(inspect("{\"data\":{\"other\":{\"token\":\"sensitive\"}}}").contains("解析不匹配"))
        assertTrue(inspect("{\"data\":{\"model\":[1]}}").contains("解析不匹配"))
        assertTrue(inspect("{\"data\":{\"model\":[{}]}}", 1).contains("已解析"))
    }

    @Test fun neverIncludesRawServerValuesInDiagnostic() {
        val diagnostic = inspect("{\"ret\":[\"FAIL::secret-token\"],\"data\":{\"errorCode\":\"secret-token\",\"userId\":\"secret-token\"}}")
        assertFalse(diagnostic.contains("secret-token"))
    }

    @Test fun malformedJsonIsNotReportedAsEmptyData() {
        assertTrue(inspect("not-json-secret-token").contains("响应格式无效"))
    }

    @Test fun surfacesSafeNetworkRetCodeOnEmptyResponseWithoutLeakingRawValues() {
        assertEquals(
            "无响应（ANDROID_SYS_NETWORK_ERROR）",
            CoinResponseDiagnostics.describe("", 0, "ANDROID_SYS_NETWORK_ERROR")
        )
        val unknown = CoinResponseDiagnostics.describe("", 0, "RAW_SECRET_TOKEN")
        assertFalse(unknown.contains("RAW_SECRET_TOKEN"))
        assertEquals("无响应（空内容或 null）", unknown)
    }
}
