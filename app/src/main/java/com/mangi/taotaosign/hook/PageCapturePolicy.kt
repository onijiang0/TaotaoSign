package com.mangi.taotaosign.hook

/** Accept only API names, never URLs, request parameters, or payload values. */
internal object PageCapturePolicy {
    private val apiName = Regex("(?i)mtop\\.[a-z0-9_]+(?:\\.[a-z0-9_]+){1,20}")
    fun accepts(api: String): Boolean = api.length <= 160 && apiName.matches(api)
}
