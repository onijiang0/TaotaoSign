package com.mangi.taotaosign.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class MtopAttemptPolicyTest {
    @Test fun responseLossMustNotCauseAutomaticReplay() {
        val policy = try { Class.forName("com.mangi.taotaosign.hook.rpc.bridge.MtopAttemptPolicy") } catch (_: ClassNotFoundException) { null }
        assertNotNull("missing Mtop single-attempt policy", policy)
        val method = policy!!.getDeclaredMethod("maxAttempts", Int::class.javaPrimitiveType)
        method.isAccessible = true
        assertEquals(1, method.invoke(null, 0))
        assertEquals(1, method.invoke(null, 1))
        assertEquals(1, method.invoke(null, 5))
    }
}
