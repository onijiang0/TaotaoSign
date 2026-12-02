package com.mangi.taotaosign.task.AnswerAI

import org.junit.Assert.*
import org.junit.Test

class AiSettingsGuardTest {
    private fun invoke(name: String, vararg args: String?): Any? {
        val type = try { Class.forName("com.mangi.taotaosign.task.AnswerAI.AiSettingsGuard") } catch (_: ClassNotFoundException) { null }
        assertNotNull("AI settings safety guard is missing", type)
        return type!!.getMethod(name, *Array(args.size) { String::class.java })
            .invoke(type.getField("INSTANCE").get(null), *args)
    }
    @Test fun nullAndWhitespaceFieldsAreNotUsable() {
        assertEquals(false, invoke("isReady", null, "url", "key"))
        assertEquals(false, invoke("isReady", "model", null, "key"))
        assertEquals(false, invoke("isReady", "model", "url", " "))
        assertEquals(true, invoke("isReady", "model", "url", "key"))
    }
    @Test fun changedEndpointRequiresKeyReplacement() {
        assertEquals(true, invoke("endpointChanged", "https://old.test/v1", "https://new.test/v1"))
        assertEquals(false, invoke("endpointChanged", "https://same.test/v1/", " https://same.test/v1 "))
    }
}
