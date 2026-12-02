package com.mangi.taotaosign.hook

import java.util.IdentityHashMap

internal class ResponseIdentityCorrelation(private val capacity: Int) {
    data class Summary(val bridgeObjects: Int, val matched: Int, val nullBridge: Int, val overflow: Int)
    private val flags = IdentityHashMap<Any, Int>()
    private var nullBridge = 0
    private var overflow = 0

    @Synchronized fun bridge(response: Any?) {
        if (response == null) { nullBridge++; return }
        mark(response, 1)
    }
    @Synchronized fun proxy(response: Any?) { if (response != null) mark(response, 2) }
    private fun mark(response: Any, bit: Int) {
        val previous = flags[response]
        if (previous == null && flags.size >= capacity) { overflow++; return }
        flags[response] = (previous ?: 0) or bit
    }
    @Synchronized fun summary(): Summary = Summary(
        flags.values.count { it and 1 != 0 }, flags.values.count { it == 3 }, nullBridge, overflow
    )
}
