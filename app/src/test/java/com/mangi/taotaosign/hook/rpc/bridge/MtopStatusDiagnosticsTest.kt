package com.mangi.taotaosign.hook.rpc.bridge

import org.junit.Assert.*
import org.junit.Test

class MtopStatusDiagnosticsTest {
    @Test fun reportsStatusWithoutExposingResponseValues() {
        val klass = try { Class.forName("com.mangi.taotaosign.hook.rpc.bridge.MtopStatusDiagnostics") } catch (_: ClassNotFoundException) { null }
        assertNotNull(klass)
        val method = klass!!.getMethod("describe", Any::class.java, Any::class.java, Any::class.java)
        val text = method.invoke(null, FakeResponse(), null, null) as String
        assertTrue(text.contains("retCode=present"))
        assertTrue(text.contains("retMsg=present"))
        assertTrue(text.contains("body=null"))
        assertFalse(text.contains("private"))
    }

    class FakeResponse {
        fun getRetCode() = "private-token"
        fun getRetMsg() = "private-message"
        fun getResponseCode() = 403
    }

    @Test fun classifiesKnownNetworkErrorsWithoutLoggingUnknownCodesOrMessages() {
        val known = MtopStatusDiagnostics.describe(ErrorResponse("FAIL_SYS_NETWORK_ERROR"), null, null)
        assertTrue(known.contains("errorClass=network"))
        assertTrue(known.contains("safeCode=FAIL_SYS_NETWORK_ERROR"))
        val unknown = MtopStatusDiagnostics.describe(ErrorResponse("private-token"), null, null)
        assertTrue(unknown.contains("safeCode=other"))
        assertFalse(unknown.contains("private-token"))
        assertFalse(unknown.contains("private-message"))
    }

    class ErrorResponse(private val code: String) {
        fun getRetCode() = code
        fun getRetMsg() = "private-message"
        fun isNetworkError() = true
    }

    @Test fun classifiesDnsFailureWithoutExposingHostOrMessage() {
        val text = MtopStatusDiagnostics.describe(DnsResponse(), null, null)
        assertTrue(text.contains("networkDetail=dns"))
        assertFalse(text.contains("example.private"))
    }

    class DnsResponse {
        fun getRetCode() = "ANDROID_SYS_NETWORK_ERROR"
        fun getRetMsg() = "java.net.UnknownHostException: example.private"
        fun isNetworkError() = true
    }
}
