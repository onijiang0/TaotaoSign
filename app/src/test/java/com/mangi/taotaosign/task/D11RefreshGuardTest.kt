package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class D11RefreshGuardTest {
    private fun select(response: String): String? {
        val type = try { Class.forName("com.mangi.taotaosign.task.D11RefreshGuard") }
        catch (_: ClassNotFoundException) { throw AssertionError("credential refresh guard is missing") }
        return type.getMethod("selectParams", String::class.java, String::class.java)
            .invoke(type.getField("INSTANCE").get(null), response, "42") as String?
    }
    @Test fun emptyOrBadResponseStopsBeforeClick() {
        assertNull(select("")); assertNull(select("null")); assertNull(select("invalid"))
        assertNull(select("""{"ret":["FAIL_SYS"],"data":{"model":[]}}"""))
    }
    @Test fun missingTaskOrCredentialsStopsBeforeClick() {
        assertNull(select("""{"ret":["SUCCESS"],"data":{"model":[]}}"""))
        assertNull(select("""{"ret":["SUCCESS"],"data":{"model":[{"taskParams":{"deliveryId":"42","implId":"x"}}]}}"""))
    }
    @Test fun validTargetRefreshIsAccepted() {
        val result = select("""{"ret":["SUCCESS"],"data":{"model":[{"taskParams":{"deliveryId":"42","implId":"x","fromToken":"y"}}]}}""")
        assertNotNull(result)
    }
}
