package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class BridgeCorrelationTest {
    @Test fun simultaneousRequestsAreMatchedByObjectIdentity() {
        val tracker = BridgeCorrelation(4)
        val first = String(charArrayOf('x'))
        val second = String(charArrayOf('x'))
        assertEquals(1, tracker.begin(first))
        assertEquals(2, tracker.begin(second))
        assertEquals(2, tracker.finish(second))
        assertEquals(1, tracker.finish(first))
        assertNull(tracker.finish(first))
    }

    @Test fun boundsSamplesAndDoesNotReplaceExistingAssociation() {
        val tracker = BridgeCorrelation(1)
        val first = Any()
        assertEquals(1, tracker.begin(first))
        assertNull(tracker.begin(first))
        assertNull(tracker.begin(Any()))
        assertEquals(1, tracker.finish(first))
        assertNull(tracker.begin(Any()))
    }
}
