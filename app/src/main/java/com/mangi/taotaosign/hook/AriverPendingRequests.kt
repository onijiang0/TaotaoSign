package com.mangi.taotaosign.hook

internal class AriverPendingRequests(private val maxEntries: Int, private val ttlMs: Long) {
    data class Request(val timestamp: Long, val method: String, val params: String,
                       val forward: Boolean = false, val url: String = "")
    private data class Pending(val request: Request, val registeredAt: Long)
    private val entries = java.util.IdentityHashMap<Any, Pending>()

    init { require(maxEntries > 0 && ttlMs > 0) }

    @Synchronized fun register(callback: Any, request: Request, now: Long) {
        expire(now)
        entries.remove(callback)
        if (entries.size >= maxEntries) {
            val oldest = entries.entries.minByOrNull { it.value.registeredAt }
            if (oldest != null) entries.remove(oldest.key)
        }
        entries[callback] = Pending(request, now)
    }

    @Synchronized fun take(callback: Any, now: Long): Request? {
        expire(now)
        return entries.remove(callback)?.request
    }

    private fun expire(now: Long) {
        val iterator = entries.values.iterator()
        while (iterator.hasNext()) {
            if (now - iterator.next().registeredAt >= ttlMs) iterator.remove()
        }
    }
}
