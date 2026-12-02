package com.mangi.taotaosign.ui

import org.junit.Assert.*
import org.junit.Test

class SettingsThemePolicyTest {
    @Test fun dynamicColorRequiresEnabledSettingAndAndroid12() {
        val type = try { Class.forName("com.mangi.taotaosign.ui.SettingsThemePolicy") } catch (_: ClassNotFoundException) { null }
        assertNotNull(type)
        val decide = type!!.getMethod("useDynamic", Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        assertEquals(true, decide.invoke(null, true, 31))
        assertEquals(false, decide.invoke(null, true, 30))
        assertEquals(false, decide.invoke(null, false, 34))
    }
}
