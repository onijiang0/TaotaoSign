package com.mangi.taotaosign.ui

import org.junit.Assert.*
import org.junit.Test

class CommandRequestsTest {
    @Test fun unrelatedQueriesRemainAvailableWhileCoinQueryIsPending() {
        val requests = CommandRequests()
        assertTrue(requests.begin("coin-list", "a"))
        assertTrue(requests.isBusy("coin-list"))
        assertFalse(requests.isBusy("farm-list"))
        assertFalse(requests.isBusy("list"))
        assertTrue(requests.begin("farm-list", "b"))
        assertTrue(requests.begin("list", "c"))
        assertFalse(requests.begin("coin-list", "d"))
    }

    @Test fun staleCompletionCannotReleaseANewerRequest() {
        val requests = CommandRequests()
        assertTrue(requests.begin("coin-list", "old"))
        assertTrue(requests.finish("coin-list", "old"))
        assertTrue(requests.begin("coin-list", "new"))
        assertFalse(requests.finish("coin-list", "old"))
        assertTrue(requests.isBusy("coin-list"))
        requests.clear()
        assertFalse(requests.finish("coin-list", "new"))
    }

    @Test fun listingAndReleasingTheSameRecordsCannotOverlap() {
        val requests = CommandRequests()
        assertTrue(requests.begin("list", "a"))
        assertFalse(requests.begin("release", "b"))
        assertTrue(requests.isBusy("release"))
        assertTrue(requests.begin("evidence", "c"))
    }
}
