package com.mangi.taotaosign.ui

import java.io.File

/** The ordered broadcast is the command; it does not depend on a marker file. */
object ManualRunEntry {
    fun send(sendBroadcast: () -> Unit) = sendBroadcast()
}

data class LogCleanupResult(val deleted: Int, val failures: List<String>)

object LogCleanup {
    fun clear(directory: File): LogCleanupResult {
        if (!directory.exists()) return LogCleanupResult(0, emptyList())
        val entries = directory.listFiles() ?: return LogCleanupResult(0, listOf("无法读取日志目录"))
        var deleted = 0
        val failures = mutableListOf<String>()
        for (file in entries) {
            if (!file.isFile) continue // Keep backup directories and other non-files.
            try {
                if (file.length() == 0L) continue
                java.io.FileOutputStream(file, false).use { }
                deleted++
            } catch (_: Exception) {
                failures.add(file.name)
            }
        }
        return LogCleanupResult(deleted, failures)
    }
}
