package com.mangi.taotaosign.hook

/** Bounded, payload-free samples for a single temporary diagnostic session. */
internal class MtopStackCapture(private val limit: Int) {
    private val seen = HashMap<String, Long>()
    private var count = 0

    @Synchronized fun accept(stack: String, now: Long = System.nanoTime() / 1_000_000L): Boolean {
        if (count >= limit) return false
        val previous = seen[stack]
        if (previous != null && now - previous < 10_000L) return false
        seen[stack] = now
        count++
        return true
    }

    companion object {
        fun format(frames: Array<StackTraceElement>, maxDepth: Int): String =
            frames.take(maxDepth).joinToString(" <- ") { "${it.className}.${it.methodName}" }
    }
}
