package com.mangi.taotaosign.ui

import org.junit.Assert.*
import org.junit.Test

class IndependentReplyGateTest {
    @Test fun ignoresWrongAndDuplicateReplies() {
        val type = try { Class.forName("com.mangi.taotaosign.ui.IndependentReplyGate") } catch (_: ClassNotFoundException) { null }
        assertNotNull("independent reply matching is required", type)
        val gate = type!!.getConstructor(String::class.java).newInstance("request-1")
        val accept = type.getMethod("accept", String::class.java)
        assertEquals(false, accept.invoke(gate, "request-2"))
        assertEquals(true, accept.invoke(gate, "request-1"))
        assertEquals(false, accept.invoke(gate, "request-1"))
    }
}
