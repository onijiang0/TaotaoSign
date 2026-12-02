package com.mangi.taotaosign.hook

import org.junit.Assert.assertEquals
import org.junit.Test

class SpyResponseCaptureTest {
    private fun limit(api: String): Int {
        val type = Class.forName("com.mangi.taotaosign.hook.SpyResponseCapture")
        val instance = type.getField("INSTANCE").get(null)
        return type.getMethod("limit", String::class.java).invoke(instance, api) as Int
    }

    @Test fun targetedResponsesRetainFullAcceptedPayload() {
        assertEquals(300000, limit("mtop.coingame.town.task2"))
        assertEquals(300000, limit("mtop.taobao.pentaprism.scene.award"))
    }

    @Test fun unrelatedResponseLimitsStayUnchanged() {
        assertEquals(4000, limit("mtop.example.scene.query"))
        assertEquals(400, limit("mtop.example.other"))
    }
}
