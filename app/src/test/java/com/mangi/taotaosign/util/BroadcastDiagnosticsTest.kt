package com.mangi.taotaosign.util

import org.junit.Assert.assertEquals
import org.junit.Test

class BroadcastDiagnosticsTest {
    @Test fun diagnosticContainsOnlyCorrelationAndResultMetadata() {
        val cls = Class.forName("com.mangi.taotaosign.util.BroadcastDiagnostics")
        val instance = cls.getField("INSTANCE").get(null)
        val method = cls.getMethod("format", String::class.java, String::class.java, String::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
        val text = method.invoke(instance, "reply", "status", "abc-123", -1, true)
        assertEquals("stage=reply action=status id=abc-123 code=-1 hasData=true", text)
    }

    @Test fun diagnosticIdCannotInjectLogLines() {
        val cls = Class.forName("com.mangi.taotaosign.util.BroadcastDiagnostics")
        val instance = cls.getField("INSTANCE").get(null)
        val method = cls.getMethod("format", String::class.java, String::class.java, String::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
        assertEquals("stage=reply action=status id=invalid code=0 hasData=false", method.invoke(instance, "reply", "status", "bad\ninjected", 0, false))
    }
}
