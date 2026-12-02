package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class MtopObservationPolicyTest {
    @Test fun normalModeDoesNotCapturePayloadButExplicitDiagnosticsCanObserve() {
        val type = try { Class.forName("com.mangi.taotaosign.hook.MtopObservationPolicy") } catch (_: ClassNotFoundException) { null }
        assertNotNull("missing observation policy", type)
        val instance = type!!.getField("INSTANCE").get(null)
        val method = type.declaredMethods.first { it.name.startsWith("capturePayload") }
        method.isAccessible = true
        assertFalse(method.invoke(instance, false, false) as Boolean)
        assertTrue(method.invoke(instance, true, false) as Boolean)
        assertTrue(method.invoke(instance, false, true) as Boolean)
    }
}
