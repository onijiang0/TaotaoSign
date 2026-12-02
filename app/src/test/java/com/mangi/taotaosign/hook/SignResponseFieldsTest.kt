package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class SignResponseFieldsTest {
    @Test fun extractsSignStatusButNeverCredentials() {
        val type = try { Class.forName("com.mangi.taotaosign.hook.SignResponseFields") } catch (_: ClassNotFoundException) { null }
        assertNotNull("签到字段提取器尚未实现", type)
        val instance = type!!.getField("INSTANCE").get(null)
        val result = type.getMethod("extract", String::class.java).invoke(instance,
            """{"data":{"signStatus":"SIGNED","signed":true,"signToken":"secret-value","userId":"123456789"}}""") as String
        assertTrue(result.contains("signStatus=SIGNED"))
        assertTrue(result.contains("signed=true"))
        assertFalse(result.contains("secret-value"))
        assertFalse(result.contains("123456789"))
    }

    @Test fun hidesUnexpectedStringsEvenUnderStatusKeys() {
        val type = Class.forName("com.mangi.taotaosign.hook.SignResponseFields")
        val instance = type.getField("INSTANCE").get(null)
        val result = type.getMethod("extract", String::class.java).invoke(instance,
            """{"signStatus":"privateSecret123","signed":true}""") as String
        assertFalse(result.contains("privateSecret123"))
        assertTrue(result.contains("signed=true"))
    }
}
