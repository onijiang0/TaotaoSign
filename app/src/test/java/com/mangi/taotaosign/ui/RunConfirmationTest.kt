package com.mangi.taotaosign.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunConfirmationTest {
    @Test fun runRequiresConfirmationAndCancelDoesNotExecute() {
        val type = try { Class.forName("com.mangi.taotaosign.ui.RunConfirmation") }
            catch (e: ClassNotFoundException) { throw AssertionError("Run confirmation is missing", e) }
        val state = type.getDeclaredConstructor().newInstance()
        val request = type.getDeclaredMethod("request")
        val cancel = type.getDeclaredMethod("cancel")
        val confirm = type.getDeclaredMethod("confirm")
        val visible = type.getDeclaredMethod("isVisible")
        assertFalse(visible.invoke(state) as Boolean)
        request.invoke(state)
        assertTrue(visible.invoke(state) as Boolean)
        cancel.invoke(state)
        assertFalse(confirm.invoke(state) as Boolean)
        request.invoke(state)
        assertTrue(confirm.invoke(state) as Boolean)
        assertFalse(confirm.invoke(state) as Boolean)
        assertEquals(false, visible.invoke(state))
    }
}
