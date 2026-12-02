package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class D11CompletionStatusTest {
    @Test fun completionMustNotBeInferredFromAnAbsentServerProgress() {
        assertEquals(D11CompletionStatus.UNKNOWN, D11CompletionStatus.fromProgress(null, null, false))
        assertEquals(D11CompletionStatus.UNKNOWN, D11CompletionStatus.fromProgress(1, 0, false))
        assertEquals(D11CompletionStatus.INCOMPLETE, D11CompletionStatus.fromProgress(1, 10, false))
        assertEquals(D11CompletionStatus.COMPLETE, D11CompletionStatus.fromProgress(10, 10, false))
        assertEquals(D11CompletionStatus.COMPLETE, D11CompletionStatus.fromProgress(null, null, true))
    }
}
