package com.mangi.taotaosign.service

internal object ProviderCallTrace {
    fun <T> run(binderPresent: Boolean, log: (String) -> Unit, forward: () -> T): T {
        fun report(event: String) { try { log(event) } catch (_: Throwable) {} }
        report("call binder_non_null=$binderPresent")
        return try {
            val result = forward()
            report("returned non_null=${result != null}")
            result
        } catch (failure: Throwable) {
            report("threw")
            throw failure
        }
    }
}
