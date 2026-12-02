package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class SignCalendarValuesTest {
    private fun extract(json: String): String {
        val type = try { Class.forName("com.mangi.taotaosign.hook.SignCalendarValues") }
        catch (_: ClassNotFoundException) { throw AssertionError("签到日历安全枚举提取器尚未实现") }
        return type.getMethod("describe", String::class.java).invoke(type.getField("INSTANCE").get(null), json) as String
    }

    @Test fun onlyCalendarEnumsAreExposed() {
        val json = """{"data":{"model":{"dailyHomePage":{"userSign":{"signCard":{"shortCalendar":{"calendar":[{"isToday":"true","signed":"true","secret":"private"},{"isToday":"false","signed":"secret"}]}}}}}},"signed":"private"}"""
        assertEquals("index=0 isToday=true signed=true\nindex=1 isToday=false signed=unknown", extract(json))
    }

    @Test fun absentOrMalformedCalendarProducesNoValues() {
        assertEquals("", extract("{\"signed\":\"true\"}"))
        assertEquals("", extract("not-json"))
    }
}
