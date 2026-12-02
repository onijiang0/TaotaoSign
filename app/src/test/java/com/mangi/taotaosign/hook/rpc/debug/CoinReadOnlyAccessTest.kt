package com.mangi.taotaosign.hook.rpc.debug

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class CoinReadOnlyAccessTest {
    @Test fun tokenIsRequiredAndConsumedOnlyOnce() {
        val dir = Files.createTempDirectory("coin-access").toFile()
        val file = dir.resolve("token")
        val token = "a".repeat(64)
        file.writeText(token)
        assertFalse(CoinReadOnlyAccess.consume(file, null))
        assertFalse(CoinReadOnlyAccess.consume(file, "b".repeat(64)))
        assertTrue(CoinReadOnlyAccess.consume(file, token))
        assertFalse(CoinReadOnlyAccess.consume(file, token))
    }

    @Test fun invalidTokenFilesFailClosed() {
        val file = Files.createTempFile("coin-access", ".token").toFile()
        file.writeText("not-a-token")
        assertFalse(CoinReadOnlyAccess.consume(file, "not-a-token"))
        assertFalse(CoinReadOnlyAccess.consume(file, "a".repeat(64)))
    }
}
