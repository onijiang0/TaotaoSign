package com.mangi.taotaosign.task

import kotlin.random.Random

object TaskDelayPolicy {
    fun shouldWaitAfter(completed: Boolean, hasNext: Boolean): Boolean = completed && hasNext

    fun choose(enabled: Boolean, preset: Int, customMin: Int, customMax: Int,
               category: Boolean, minimumMs: Long, random: Random): Long {
        val floor = minimumMs.coerceAtLeast(0L)
        if (!enabled) return floor
        val customValid = customMin in 1..300 && customMax in customMin..300
        val range = when {
            preset == 0 -> if (category) 10..20 else 6..10
            preset == 2 -> if (category) 40..60 else 20..30
            preset == 3 && customValid -> customMin..customMax
            else -> if (category) 20..40 else 10..20
        }
        val chosen = random.nextLong(range.first * 1_000L, range.last * 1_000L + 1L)
        return maxOf(floor, chosen)
    }
}
