package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class PageCapturePolicyTest {
    @Test fun includesNonCoinMtopWithoutAcceptingUntrustedNames() {
        val type = try { Class.forName("com.mangi.taotaosign.hook.PageCapturePolicy") } catch (_: ClassNotFoundException) { null }
        assertNotNull("全页入口策略不存在", type)
        val instance = type!!.getField("INSTANCE").get(null)
        val method = type.getMethod("accepts", String::class.java)
        assertEquals(true, method.invoke(instance, "mtop.taobao.pentaprism.scene.queryItem"))
        assertEquals(true, method.invoke(instance, "mtop.taobao.example.query"))
        assertEquals(false, method.invoke(instance, "https://example.com/?token=secret"))
    }
}
