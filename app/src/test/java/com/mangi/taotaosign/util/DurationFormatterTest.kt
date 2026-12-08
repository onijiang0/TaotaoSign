package com.mangi.taotaosign.util

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationFormatterTest {
    @Test
    fun formatsMillisSecondsAndMinutesCleanly() {
        assertEquals("0ms", DurationFormatter.format(-10L))
        assertEquals("0ms", DurationFormatter.format(0L))
        assertEquals("680ms", DurationFormatter.format(680L))
        assertEquals("1秒", DurationFormatter.format(1_000L))
        assertEquals("24.6秒", DurationFormatter.format(24_585L))
        assertEquals("1分", DurationFormatter.format(60_000L))
        assertEquals("1分20秒", DurationFormatter.format(80_234L))
        assertEquals("2分5秒", DurationFormatter.format(125_400L))
    }
}
