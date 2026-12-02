package com.mangi.taotaosign.hook

/** Holds account identifiers in memory only for the lifetime of one diagnostic. */
class AccountComparison(private val startedAt: Long) {
    private var previousLogin: String? = null
    private var previousMtop: String? = null
    private var expired = false

    fun sample(now: Long, login: String?, mtop: String?): String {
        if (expired || now - startedAt >= 180_000L || now < startedAt) {
            previousLogin = null
            previousMtop = null
            expired = true
            return "expired"
        }
        if (login.isNullOrBlank() || mtop.isNullOrBlank()) return "unknown,unknown"
        val agreement = if (login == mtop) "same" else "different"
        val change = when {
            previousLogin == null -> "baseline"
            previousLogin != login || previousMtop != mtop -> "changed"
            else -> "unchanged"
        }
        previousLogin = login
        previousMtop = mtop
        return "$agreement,$change"
    }
}
