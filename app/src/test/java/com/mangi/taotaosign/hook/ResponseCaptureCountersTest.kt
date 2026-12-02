package com.mangi.taotaosign.hook

import org.junit.Assert.assertEquals
import org.junit.Test

class ResponseCaptureCountersTest {
    @Test fun countsEachObservationWithoutMixingStages() {
        val counters = ResponseCaptureCounters()
        counters.increment(ResponseCaptureCounters.Stage.HIT)
        counters.increment(ResponseCaptureCounters.Stage.HIT)
        counters.increment(ResponseCaptureCounters.Stage.RESPONSE_PRESENT)
        counters.increment(ResponseCaptureCounters.Stage.BYTES_EMPTY)
        counters.increment(ResponseCaptureCounters.Stage.FILTERED)
        counters.increment(ResponseCaptureCounters.Stage.DUPLICATE)
        val snapshot = counters.snapshot()
        assertEquals(2L, snapshot[ResponseCaptureCounters.Stage.HIT])
        assertEquals(1L, snapshot[ResponseCaptureCounters.Stage.RESPONSE_PRESENT])
        assertEquals(1L, snapshot[ResponseCaptureCounters.Stage.BYTES_EMPTY])
        assertEquals(1L, snapshot[ResponseCaptureCounters.Stage.FILTERED])
        assertEquals(1L, snapshot[ResponseCaptureCounters.Stage.DUPLICATE])
        assertEquals(0L, snapshot[ResponseCaptureCounters.Stage.ERROR])
    }
}
