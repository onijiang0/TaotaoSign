package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class TaskDelayPolicyTest {
    private fun choose(enabled: Boolean, preset: Int, min: Int, max: Int, category: Boolean, floor: Long, seed: Int): Long {
        val type = Class.forName("com.mangi.taotaosign.task.TaskDelayPolicy")
        val instance = type.getField("INSTANCE").get(null)
        val method = type.getMethod("choose", Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
            Long::class.javaPrimitiveType, Random::class.java)
        return method.invoke(instance, enabled, preset, min, max, category, floor, Random(seed)) as Long
    }

    @Test fun standardDelayStaysWithinAdvertisedRanges() {
        repeat(100) { seed ->
            assertTrue(choose(true, 1, 0, 0, true, 0, seed) in 20_000L..40_000L)
            assertTrue(choose(true, 1, 0, 0, false, 0, seed) in 10_000L..20_000L)
        }
    }

    @Test fun disabledDelayAndShortCustomDelayNeverBypassSafetyMinimum() {
        assertEquals(6_000L, choose(false, 1, 0, 0, false, 6_000L, 1))
        assertEquals(8_000L, choose(true, 3, 1, 2, false, 8_000L, 1))
    }

    @Test fun invalidCustomRangeFallsBackToStandard() {
        assertTrue(choose(true, 3, 30, 2, true, 0, 1) in 20_000L..40_000L)
    }

    @Test fun onlyCompletedTasksWithFollowingTaskNeedSwitchDelay() {
        val type = Class.forName("com.mangi.taotaosign.task.TaskDelayPolicy")
        val instance = type.getField("INSTANCE").get(null)
        val method = type.getMethod("shouldWaitAfter", Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
        assertEquals(true, method.invoke(instance, true, true))
        assertEquals(false, method.invoke(instance, false, true))
        assertEquals(false, method.invoke(instance, true, false))
    }
}
