package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class D11PendingProgressTest {
    private fun progress(raw: String): String? {
        val type = try { Class.forName("com.mangi.taotaosign.task.D11PendingProgress") }
        catch (_: ClassNotFoundException) { throw AssertionError("pending progress reader missing") }
        return type.getMethod("read", String::class.java, String::class.java)
            .invoke(type.getField("INSTANCE").get(null), raw, "42") as String?
    }
    @Test fun readsOnlyMatchingTaskProgress() {
        val raw = """{"ret":["SUCCESS"],"data":{"model":[{"taskParams":{"deliveryId":"41"},"progress":{"times":9,"maxTimes":10}},{"taskParams":{"deliveryId":"42"},"progress":{"times":4,"maxTimes":5}}]}}"""
        assertEquals("4/5", progress(raw))
    }
    @Test fun rejectsFailureMissingAmbiguousOrInvalidProgress() {
        assertNull(progress(""))
        assertNull(progress("""{"ret":["FAIL"],"data":{"model":[]}}"""))
        assertNull(progress("""{"ret":["SUCCESS"],"data":{"model":[{"taskParams":{"deliveryId":"42"},"progress":{"times":4}}]}}"""))
        assertNull(progress("""{"ret":["SUCCESS"],"data":{"model":[{"taskParams":{"deliveryId":"42"},"progress":{"times":4,"maxTimes":5}},{"taskParams":{"deliveryId":"42"},"progress":{"times":1,"maxTimes":5}}]}}"""))
    }
}
