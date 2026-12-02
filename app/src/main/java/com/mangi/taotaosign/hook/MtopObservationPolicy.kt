package com.mangi.taotaosign.hook

internal object MtopObservationPolicy {
    fun capturePayload(debug: Boolean, diagnostic: Boolean): Boolean = debug || diagnostic
}
