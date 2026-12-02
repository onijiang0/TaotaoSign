package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class RawLogLeaseTest {
    @Test fun leaseExpiresAndSurvivesProcessRecreation() {
        val file = Files.createTempDirectory("raw-lease").resolve("lease").toFile()
        assertFalse(RawLogLease.isActive(file, 1000, 500, "boot-a"))
        assertTrue(RawLogLease.enable(file, 1000, 500, "boot-a"))
        assertTrue(RawLogLease.isActive(file, 1001, 501, "boot-a"))
        assertFalse(RawLogLease.isActive(file, 901000, 900500, "boot-a"))
        assertFalse(RawLogLease.isActive(file, 999, 501, "boot-a"))
        assertFalse(RawLogLease.isActive(file, 1001, 499, "boot-a"))
        assertFalse(RawLogLease.isActive(file, 1001, 501, "boot-b"))
        assertFalse(RawLogLease.isActive(file, 1001, 501, null))
    }

    @Test fun revokeAndCorruptDataFailClosed() {
        val file = Files.createTempDirectory("raw-lease").resolve("lease").toFile()
        assertTrue(RawLogLease.enable(file, 1000, 500, "boot-a"))
        assertTrue(RawLogLease.revoke(file))
        assertFalse(RawLogLease.isActive(file, 1001, 501, "boot-a"))
        file.writeText("broken")
        assertFalse(RawLogLease.isActive(file, 1001, 501, "boot-a"))
        file.writeText("${Long.MIN_VALUE},0,boot-a")
        assertFalse(RawLogLease.isActive(file, Long.MAX_VALUE, 501, "boot-a"))
    }

    @Test fun expiredLeaseStopsPlaintextAtSanitizer() {
        val file = Files.createTempDirectory("raw-lease").resolve("lease").toFile()
        assertTrue(RawLogLease.enable(file, 1000, 500, "boot-a"))
        var wall = 1001L
        var elapsed = 501L
        val secret = """{"asac":"example-secret"}"""
        try {
            CapturePrivacy.setBypassProvider { RawLogLease.isActive(file, wall, elapsed, "boot-a") }
            assertEquals(secret, CapturePrivacy.sanitize(secret))
            wall = 901000L
            elapsed = 900500L
            assertFalse(CapturePrivacy.sanitize(secret).contains("example-secret"))
        } finally {
            CapturePrivacy.setBypassProvider { false }
        }
    }
}
