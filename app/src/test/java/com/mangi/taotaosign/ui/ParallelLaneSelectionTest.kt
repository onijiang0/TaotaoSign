package com.mangi.taotaosign.ui

import org.junit.Assert.*
import org.junit.Test

class ParallelLaneSelectionTest {
    private fun call(method: String, vararg args: Any): Any? {
        val c = try { Class.forName("com.mangi.taotaosign.ui.ParallelLaneSelection") } catch (_: ClassNotFoundException) { null }
        assertNotNull("parallel lane selection must be available", c)
        val parameterTypes = args.map { if (it is BooleanArray) BooleanArray::class.java else String::class.java }.toTypedArray()
        return c!!.getMethod(method, *parameterTypes).invoke(c.getField("INSTANCE").get(null), *args)
    }

    @Test fun selectedTasksUseIndividualLanesAndOthersShareALane() {
        assertEquals("农场|金币|其他", call("encode", booleanArrayOf(true, false, true)))
        assertEquals("其他", call("encode", booleanArrayOf(false, false, false)))
    }

    @Test fun recognizesSimpleExistingLanesWithoutAlteringThem() {
        assertArrayEquals(booleanArrayOf(true, false, true), call("decode", "农场|金币") as BooleanArray)
        assertNull(call("decode", "农场,双11|金币"))
        assertNull(call("decode", "农场|custom"))
    }
}
