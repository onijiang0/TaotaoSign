package com.mangi.taotaosign.hook

import java.io.File
import java.io.FileOutputStream

/** A time-limited, account-scoped permission; absent or malformed state fails closed. */
object RawLogLease {
    const val DURATION_MS = 15 * 60 * 1000L

    @JvmStatic fun bootId(): String? = try {
        File("/proc/sys/kernel/random/boot_id").readText().trim()
            .takeIf { it.matches(Regex("[a-fA-F0-9-]{36}")) }
    } catch (_: Exception) { null }

    @JvmStatic fun fileForUser(userId: String?): File? {
        if (userId.isNullOrBlank()) return null
        val root = com.mangi.taotaosign.util.Files.CONFIG_DIR
        val dir = if (userId == "default_tb_user") root else File(root, userId)
        return File(dir, "raw_log_lease")
    }

    @JvmStatic fun enable(file: File, wall: Long, elapsed: Long, boot: String?): Boolean =
        if (wall < 0 || elapsed < 0 || boot.isNullOrBlank() || boot.contains(',')) false
        else write(file, "$wall,$elapsed,$boot")

    @JvmStatic fun revoke(file: File): Boolean = write(file, "off")

    private fun write(file: File, value: String): Boolean = try {
        file.parentFile?.mkdirs()
        FileOutputStream(file, false).use {
            it.write(value.toByteArray(Charsets.UTF_8))
            it.fd.sync()
        }
        true
    } catch (_: Exception) { false }

    @JvmStatic fun isActive(file: File?, wall: Long, elapsed: Long, boot: String?): Boolean = try {
        if (file == null || file.length() !in 3..80) false else {
            val parts = file.readText(Charsets.UTF_8).split(',')
            if (parts.size != 3 || boot.isNullOrBlank() || parts[2] != boot) false else {
                val startWall = parts[0].toLong()
                val startElapsed = parts[1].toLong()
                startWall >= 0 && startElapsed >= 0 && wall >= startWall && elapsed >= startElapsed &&
                    wall - startWall < DURATION_MS && elapsed - startElapsed < DURATION_MS
            }
        }
    } catch (_: Exception) { false }
}
