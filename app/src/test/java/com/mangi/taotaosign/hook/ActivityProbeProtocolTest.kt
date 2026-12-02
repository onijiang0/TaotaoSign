package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class ActivityProbeProtocolTest {
    @Test fun validProbeEchoesRequestAndPayload() {
        val result = ActivityProbeProtocol.validate("probe", "request-123", "hello 淘宝")
        assertEquals("request-123", result?.first)
        assertEquals("hello 淘宝", result?.second)
    }

    @Test fun unknownCommandsAndMalformedParametersAreRejected() {
        assertNull(ActivityProbeProtocol.validate("run", "id", "hello"))
        assertNull(ActivityProbeProtocol.validate("probe", "", "hello"))
        assertNull(ActivityProbeProtocol.validate("probe", "id", "x".repeat(257)))
        assertNull(ActivityProbeProtocol.validate("probe", "x".repeat(65), "hello"))
    }

    @Test fun repeatedRequestIsAcceptedOnlyOnce() {
        val seen = ActivityProbeDeduplicator()
        assertTrue(seen.claim("first"))
        assertFalse(seen.claim("first"))
        assertTrue(seen.claim("second"))
    }
}
