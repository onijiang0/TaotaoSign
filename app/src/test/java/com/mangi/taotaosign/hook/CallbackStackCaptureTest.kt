package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class CallbackStackCaptureTest {
    @Test fun onlyMatchedSuccessfulCallbacksProduceBoundedPayloadFreeStacks() {
        val capture = CallbackStackCapture(1)
        val frames = arrayOf(
            StackTraceElement("taobao.Listener", "onSuccess", "secret-token.java", 23),
            StackTraceElement("taobao.Dispatcher", "deliver", "private.java", 42)
        )
        assertNull(capture.capture(null, "onSuccess", frames))
        assertNull(capture.capture(1, "onError", frames))
        assertEquals("taobao.Listener.onSuccess <- taobao.Dispatcher.deliver", capture.capture(1, "onSuccess", frames))
        assertNull(capture.capture(2, "onSuccess", frames))
    }
}
