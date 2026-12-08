package com.mangi.taotaosign.util

import java.util.Locale

/**
 * 将毫秒耗时格式化为易读中文文本（如 680ms / 24.6秒 / 1分20秒）。
 */
object DurationFormatter {
    @JvmStatic
    fun format(durationMs: Long): String {
        val ms = durationMs.coerceAtLeast(0L)
        if (ms < 1_000L) return "${ms}ms"
        if (ms < 60_000L) {
            val tenths = (ms + 50L) / 100L
            val whole = tenths / 10L
            val frac = tenths % 10L
            return if (frac == 0L) "${whole}秒" else String.format(Locale.CHINA, "%d.%d秒", whole, frac)
        }
        val totalSeconds = (ms + 500L) / 1_000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return if (seconds == 0L) "${minutes}分" else "${minutes}分${seconds}秒"
    }
}
