package com.mangi.taotaosign.task

internal enum class D11CompletionStatus {
    COMPLETE, INCOMPLETE, UNKNOWN;

    companion object {
        fun fromProgress(times: Int?, maxTimes: Int?, reached: Boolean): D11CompletionStatus = when {
            reached -> COMPLETE
            times == null || maxTimes == null || times < 0 || maxTimes <= 0 -> UNKNOWN
            times >= maxTimes -> COMPLETE
            else -> INCOMPLETE
        }
    }
}
