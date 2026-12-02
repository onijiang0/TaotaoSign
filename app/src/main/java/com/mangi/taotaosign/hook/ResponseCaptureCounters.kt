package com.mangi.taotaosign.hook

import java.util.concurrent.atomic.AtomicLongArray

internal class ResponseCaptureCounters {
    enum class Stage { HIT, EVENT_MISSING, RESPONSE_MISSING, RESPONSE_PRESENT, API_MISSING,
        FILTERED, BYTES_EMPTY, BYTES_TOO_LARGE, DUPLICATE, LOGGED, ERROR }
    private val counts = AtomicLongArray(Stage.entries.size)
    fun increment(stage: Stage) { counts.incrementAndGet(stage.ordinal) }
    fun snapshot(): Map<Stage, Long> = Stage.entries.associateWith { counts.get(it.ordinal) }
}
