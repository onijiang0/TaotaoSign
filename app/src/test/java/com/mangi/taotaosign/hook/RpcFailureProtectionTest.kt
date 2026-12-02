package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class RpcFailureProtectionTest {
    @Test fun literalNullResponseCountsAsFailure() {
        val m = RequestManager::class.java.getDeclaredMethod("isMtopFailure", String::class.java)
        m.isAccessible = true
        assertTrue(m.invoke(RequestManager, " null ") as Boolean)
        assertFalse(m.invoke(RequestManager, "{\"ret\":[\"SUCCESS\"]}") as Boolean)
    }
}
