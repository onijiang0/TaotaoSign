package com.mangi.taotaosign.ui

/** Accept only the first response matching this request. */
class IndependentReplyGate(private val requestId: String) {
    private var completed = false

    @Synchronized fun accept(id: String?): Boolean {
        if (completed || id != requestId) return false
        completed = true
        return true
    }
}
