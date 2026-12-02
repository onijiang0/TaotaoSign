package com.mangi.taotaosign.hook

/** Diagnostic echo only. This protocol intentionally has no task-execution command. */
object ActivityProbeProtocol {
    const val COMMAND = "com.mangi.taotaosign.probe.command"
    const val REQUEST_ID = "com.mangi.taotaosign.probe.requestId"
    const val PAYLOAD = "com.mangi.taotaosign.probe.payload"
    const val REPLY = "com.mangi.taotaosign.probe.reply"

    fun validate(command: String?, requestId: String?, payload: String?): Pair<String, String>? {
        if (command != "probe" || requestId.isNullOrBlank() || requestId.length > 64 || payload == null || payload.length > 256) return null
        return requestId to payload
    }
}

/** Bounded, process-local replay guard for duplicate lifecycle callbacks. */
internal class ActivityProbeDeduplicator {
    private val seen = LinkedHashSet<String>()

    @Synchronized fun claim(requestId: String): Boolean {
        if (!seen.add(requestId)) return false
        if (seen.size > 256) seen.remove(seen.first())
        return true
    }
}
