package com.mangi.taotaosign.hook

/** Bounded stacks for correlated successful callbacks, without file names or payloads. */
internal class CallbackStackCapture(private val limit: Int) {
    private var count = 0

    @Synchronized fun capture(id: Int?, method: String, frames: Array<StackTraceElement>): String? {
        if (id == null || method != "onSuccess" || count >= limit) return null
        count++
        return MtopStackCapture.format(frames, 50)
    }
}
