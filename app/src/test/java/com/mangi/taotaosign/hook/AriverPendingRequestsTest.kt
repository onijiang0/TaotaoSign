package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class AriverPendingRequestsTest {
    @Test fun asynchronousResponseConsumesTheOriginalRequestOnlyOnce() {
        val pending = AriverPendingRequests(10, 1000)
        val callback = Any()
        val request = AriverPendingRequests.Request(100, "method", "params")
        pending.register(callback, request, 100)
        // The RPC method may have returned before the callback arrives.
        assertEquals(request, pending.take(callback, 500))
        assertNull(pending.take(callback, 501))
    }

    @Test fun expirationAndCapacityBoundUnansweredRequests() {
        val pending = AriverPendingRequests(2, 100)
        val first = Any()
        val second = Any()
        val third = Any()
        pending.register(first, AriverPendingRequests.Request(0, "first", ""), 0)
        pending.register(second, AriverPendingRequests.Request(1, "second", ""), 1)
        pending.register(third, AriverPendingRequests.Request(2, "third", ""), 2)
        assertNull(pending.take(first, 2))
        assertEquals("second", pending.take(second, 2)?.method)
        assertNull(pending.take(third, 103))
    }

    @Test fun callbacksAreMatchedByIdentity() {
        val pending = AriverPendingRequests(2, 100)
        val first = String(charArrayOf('x'))
        val equalButDifferent = String(charArrayOf('x'))
        pending.register(first, AriverPendingRequests.Request(0, "first", ""), 0)
        assertNull(pending.take(equalButDifferent, 1))
        assertEquals("first", pending.take(first, 1)?.method)
    }
}
