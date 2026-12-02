package com.mangi.taotaosign.hook

import org.junit.Assert.assertEquals
import org.junit.Test

class ResponseIdentityCorrelationTest {
    @Test fun joinsByIdentityRegardlessOfArrivalOrder() {
        val t = ResponseIdentityCorrelation(5)
        val a = String(charArrayOf('a'))
        val b = String(charArrayOf('a'))
        t.proxy(a); t.bridge(a); t.bridge(a)
        t.bridge(b); t.proxy(b)
        assertEquals(ResponseIdentityCorrelation.Summary(2, 2, 0, 0), t.summary())
    }

    @Test fun reportsNullAndCapacitySeparatelyFromUnmatched() {
        val t = ResponseIdentityCorrelation(1)
        t.bridge(null); t.bridge(Any()); t.proxy(Any()); t.bridge(Any())
        assertEquals(ResponseIdentityCorrelation.Summary(1, 0, 1, 2), t.summary())
    }
}
