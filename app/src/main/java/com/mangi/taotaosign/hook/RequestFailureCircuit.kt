package com.mangi.taotaosign.hook

/** Run-scoped circuit. A late success cannot reopen an already tripped circuit. */
class RequestFailureCircuit {
    private var count = 0
    private var open = false

    @Synchronized fun allow(): Boolean = !open

    @Synchronized fun failure(threshold: Int): Int {
        if (!open) {
            count++
            if (count >= threshold.coerceAtLeast(1)) open = true
        }
        return count
    }

    @Synchronized fun success() {
        if (!open) count = 0
    }

    @Synchronized fun reset() {
        count = 0
        open = false
    }
}
