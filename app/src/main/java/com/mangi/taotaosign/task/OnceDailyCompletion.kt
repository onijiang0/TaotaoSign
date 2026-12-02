package com.mangi.taotaosign.task

/** A failed or interrupted run must remain eligible to run again. */
internal object OnceDailyCompletion {
    @JvmName("markIfComplete")
    fun markIfComplete(enabled: Boolean, sleeping: Boolean, failures: Int, cancellations: Int, mark: () -> Unit): Boolean {
        return markIfComplete(enabled, sleeping, failures, cancellations, false, mark)
    }

    @JvmName("markIfComplete")
    fun markIfComplete(enabled: Boolean, sleeping: Boolean, failures: Int, cancellations: Int, circuitOpen: Boolean, mark: () -> Unit): Boolean {
        if (!enabled || sleeping || failures != 0 || cancellations != 0 || circuitOpen) return false
        mark()
        return true
    }
}
