package com.mangi.taotaosign.task.AnswerAI

import org.junit.Assert.*
import org.junit.Test

class AiProviderPresetTest {
    private fun lookup(index: Int): Any? {
        val type = try { Class.forName("com.mangi.taotaosign.task.AnswerAI.AiProviderPresets") } catch (_: ClassNotFoundException) { null }
        assertNotNull("provider presets must be available", type)
        return type!!.getMethod("lookup", Int::class.javaPrimitiveType).invoke(type.getField("INSTANCE").get(null), index)
    }
    @Test fun customDoesNotOverwriteExistingSettings() { assertNull(lookup(0)) }
    @Test fun anthropicUsesItsOwnProtocolAndEndpoint() {
        val preset = lookup(4)!!
        assertEquals("https://api.anthropic.com/v1", preset.javaClass.getMethod("getBaseUrl").invoke(preset))
        assertEquals(1, preset.javaClass.getMethod("getProtocol").invoke(preset))
    }
    @Test fun qwenUsesOpenAiCompatibleEndpoint() {
        val preset = lookup(2)!!
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1", preset.javaClass.getMethod("getBaseUrl").invoke(preset))
        assertEquals(0, preset.javaClass.getMethod("getProtocol").invoke(preset))
    }
}
