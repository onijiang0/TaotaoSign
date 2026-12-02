package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class D11FlexibleBindingTest {
    @Test fun bindsCapturedIdAndFingerprintOnce() {
        val s = D11SnapshotBinding()
        val token = s.issueFlexible("a", 7, "browse", "123", "fingerprint", 1000)
        val result = s.consumeFlexible(token, "a", 7, 1001)
        assertEquals("123", result?.id)
        assertEquals("browse", result?.title)
        assertEquals("fingerprint", result?.fingerprint)
        assertNull(s.consumeFlexible(token, "a", 7, 1002))
    }

    @Test fun accountGenerationExpiryAndLegacyEntryCannotBeMixed() {
        val s = D11SnapshotBinding()
        fun issue() = s.issueFlexible("a", 7, "browse", "123", "fingerprint", 1000)
        assertNull(s.consumeFlexible(issue(), "b", 7, 1001))
        assertNull(s.consumeFlexible(issue(), "a", 8, 1001))
        assertNull(s.consumeFlexible(issue(), "a", 7, 301000))
        assertNull(s.consume(issue(), "a", 7, "browse", 1001))
        val legacy = s.issue("a", 7, "browse", "123", 1000)
        assertNull(s.consumeFlexible(legacy, "a", 7, 1001))
    }
}
