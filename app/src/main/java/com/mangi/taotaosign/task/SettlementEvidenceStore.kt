package com.mangi.taotaosign.task

import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

/** Local evidence only: configuration amounts and generic success never establish a credit. */
internal class SettlementEvidenceStore(private val directory: File) {
    companion object {
        fun recordForActiveRun(base: File?, account: String, category: String, scene: String, taskId: String,
                               requestConfirmed: Boolean, progressConfirmed: Boolean, time: Long,
                               liveAccount: () -> String?): Boolean =
            synchronized(com.mangi.taotaosign.util.maps.UserMap) {
                val users = com.mangi.taotaosign.util.maps.UserMap
                val valid = { account.isNotBlank() && users.currentUid == account && TaskRunState.isRunning() &&
                    TaskRunState.allowsAccount(account) && runCatching { liveAccount() == account }.getOrDefault(false) }
                base != null && account.isNotBlank() && users.currentUid == account &&
                    valid() &&
                    SettlementEvidenceStore(File(base, "settlement-evidence")).record(
                        account, category, scene, taskId, requestConfirmed, progressConfirmed, time, valid)
            }
    }
    data class Row(val category: String, val scene: String, val taskId: String,
                   val requestConfirmed: Boolean, val progressConfirmed: Boolean, val time: Long) {
        val credit: String get() = "待确认"
        fun display(): String {
            val label = when (category) { "coin" -> "淘金币"; "farm" -> "农场"; "d11" -> "双11"; else -> "未知" }
            val date = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(time))
            return "$label · 场景 $scene · 任务 ID $taskId · $date\n" +
                "请求结果：${if (requestConfirmed) "已确认" else "待确认"} · 服务端进度：${if (progressConfirmed) "已确认" else "待确认"} · 奖励到账：$credit"
        }
    }

    private fun owner(account: String): String? {
        if (account.isBlank()) return null
        return MessageDigest.getInstance("SHA-256").digest(account.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun record(account: String, category: String, scene: String, taskId: String,
               requestConfirmed: Boolean, progressConfirmed: Boolean, time: Long,
               allowCommit: () -> Boolean = { true }): Boolean {
        val key = owner(account) ?: return false
        if (category !in setOf("coin", "farm", "d11") ||
            !scene.matches(Regex("[0-9]{1,24}")) || !taskId.matches(Regex("[0-9]{1,24}")) || time <= 0) return false
        return try {
            if (!directory.isDirectory && !directory.mkdirs()) return false
            val name = "$key-${UUID.randomUUID()}"
            val temp = File(directory, "$name.tmp")
            val dest = File(directory, "$name.evidence")
            if (!temp.createNewFile()) return false
            val value = "v1\n$category\n$scene\n$taskId\n$requestConfirmed\n$progressConfirmed\n$time\n"
            FileOutputStream(temp).use { it.write(value.toByteArray(Charsets.UTF_8)); it.fd.sync() }
            if (!allowCommit()) { temp.delete(); return false }
            temp.renameTo(dest)
        } catch (_: Exception) { false }
    }

    fun list(account: String): List<Row> {
        val key = owner(account) ?: return emptyList()
        if (!directory.exists()) return emptyList()
        if (!directory.isDirectory) throw java.io.IOException("Evidence storage is not a directory")
        val files = directory.listFiles() ?: throw java.io.IOException("Cannot list evidence storage")
        return files.asSequence().filter {
            it.name.startsWith("$key-") && it.name.endsWith(".evidence") && it.isFile && it.length() <= 512 &&
                runCatching { it.canonicalFile.parentFile == directory.canonicalFile }.getOrDefault(false)
        }.mapNotNull { file ->
            try {
                val p = file.readLines(Charsets.UTF_8)
                if (p.size < 7 || p[0] != "v1" || p[1] !in setOf("coin", "farm", "d11") ||
                    !p[2].matches(Regex("[0-9]{1,24}")) || !p[3].matches(Regex("[0-9]{1,24}")) ||
                    p[4] !in setOf("true", "false") || p[5] !in setOf("true", "false")) null
                else p[6].toLongOrNull()?.takeIf { it > 0 }?.let {
                    Row(p[1], p[2], p[3], p[4] == "true", p[5] == "true", it)
                }
            } catch (_: Exception) { null }
        }.sortedByDescending { it.time }.take(100).toList()
    }
}
