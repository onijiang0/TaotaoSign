package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class AccountComparisonTest {
    @Test fun outputsOnlyAgreementAndChangesAndExpires() {
        val type = Class.forName("com.mangi.taotaosign.hook.AccountComparison")
        val instance = type.getDeclaredConstructor(Long::class.javaPrimitiveType).newInstance(1000L)
        val sample = type.getDeclaredMethod("sample", Long::class.javaPrimitiveType, String::class.java, String::class.java)
        assertEquals("same,baseline", sample.invoke(instance, 1000L, "alice-secret", "alice-secret"))
        assertEquals("different,changed", sample.invoke(instance, 2000L, "bob-secret", "alice-secret"))
        assertEquals("unknown,unknown", sample.invoke(instance, 3000L, null, "alice-secret"))
        assertEquals("expired", sample.invoke(instance, 181000L, "alice-secret", "alice-secret"))
    }
}
