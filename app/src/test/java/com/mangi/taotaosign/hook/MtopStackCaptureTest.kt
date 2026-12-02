package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class MtopStackCaptureTest {
    @Test fun recordsOnlyClassAndMethodAndLimitsDepth() {
        val frames = arrayOf(
            StackTraceElement("example.Page", "open", "private-token.kt", 123),
            StackTraceElement("example.Request", "send", "secret.kt", 456),
            StackTraceElement("example.Extra", "call", "extra.kt", 789)
        )
        assertEquals("example.Page.open <- example.Request.send", MtopStackCapture.format(frames, 2))
    }

    @Test fun deduplicatesStacksAndBoundsDistinctSamples() {
        val capture = MtopStackCapture(2)
        assertTrue(capture.accept("page.open"))
        assertFalse(capture.accept("page.open"))
        assertTrue(capture.accept("other.open"))
        assertFalse(capture.accept("third.open"))
    }

    @Test fun samePathCanBeObservedAgainAfterQuietPeriod() {
        val capture = MtopStackCapture(3)
        assertTrue(capture.accept("page.open", 1000L))
        assertFalse(capture.accept("page.open", 2000L))
        assertTrue(capture.accept("page.open", 12000L))
    }
}
