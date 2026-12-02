package com.mangi.taotaosign.ui.viewmodel

/** The framework connection and a host report are independent evidence. */
object ModuleStatusPolicy {
    enum class Framework { ACTIVE, UNVERIFIED }
    enum class Host { REPORTED_ALIVE, RECENT_REPORT, UNVERIFIED }
    data class Result(val framework: Framework, val host: Host)

    fun resolve(frameworkConnected: Boolean, validHostReport: Boolean, hostConfirmedAlive: Boolean, selfHookActive: Boolean = false): Result = Result(
        framework = if (frameworkConnected || selfHookActive) Framework.ACTIVE else Framework.UNVERIFIED,
        host = when {
            !validHostReport -> Host.UNVERIFIED
            hostConfirmedAlive -> Host.REPORTED_ALIVE
            else -> Host.RECENT_REPORT
        }
    )
}
