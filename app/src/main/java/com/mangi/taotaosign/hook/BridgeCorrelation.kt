package com.mangi.taotaosign.hook

import java.util.IdentityHashMap

/** Session-local listener identities; never retains request or response data. */
internal class BridgeCorrelation(private val limit: Int) {
    private val pending = IdentityHashMap<Any, Int>()
    private var next = 1

    @Synchronized fun begin(listener: Any): Int? {
        if (next > limit || pending.containsKey(listener)) return null
        val id = next++
        pending[listener] = id
        return id
    }

    @Synchronized fun finish(listener: Any): Int? = pending.remove(listener)
}
