package com.mangi.taotaosign.task

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Fail-closed markers for settlements whose server outcome may be unknown. */
internal class PendingSettlementJournal(private val directory: File) {
    /**
     * 待核实标记的有效期：超过此时长的记录视为"结果已不可考"，
     * 自动清理并放行，避免历史残留永久阻断后续发奖/签到（当时表现为
     * "存在待核实记录或存储不可用，未重复发送"，任务永远不发包）。
     *
     * 2026-12-02：原值 30 分钟会被"任务跑满一小时才轮到下一个"的正常节奏击穿，
     * 标记在下一项复查前就过期，等于待核实机制失效；同时服务端确认"已完成"
     * 之后标记并不会被主动清理，跨天/跨场景的历史标记（scene 已不在当次
     * query 返回里）会永久卡住同名任务。因此改为分档：
     *   - 同一天内：4 小时内保留，超过视为过期放行；
     *   - 跨天：一律视为过期（当日任务按日重置，历史标记无防重意义）。
     */
    private companion object {
        const val MARKER_TTL_MS = 4 * 60 * 60 * 1000L
        val DAY_KEY = SimpleDateFormat("yyyyMMdd", Locale.US)
    }

    private fun dayKey(timeMillis: Long): String = DAY_KEY.format(Date(timeMillis))

    /** 标记是否已过期：跨天或超过 TTL 都算过期。 */
    private fun isStale(file: File): Boolean {
        if (!file.exists()) return false
        if (dayKey(file.lastModified()) != dayKey(System.currentTimeMillis())) return true
        return System.currentTimeMillis() - file.lastModified() > MARKER_TTL_MS
    }

    /** 若标记已过期则删除并返回 false（表示可以重新提交）。 */
    private fun expireIfStale(file: File): Boolean {
        if (isStale(file)) {
            return !file.delete()
        }
        return false
    }

    private fun marker(account: String, category: String, scene: String, task: String): File? {
        if (listOf(account, category, scene, task).any { it.isBlank() }) return null
        val material = listOf(account, category, scene, task).joinToString("") { "${it.length}:$it" }
        val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(directory, name + ".pending")
    }

    fun tryBegin(account: String, category: String, scene: String, task: String): Boolean =
        createMarker(account, category, scene, task, null)

    fun tryBeginCoin(account: String, scene: String, task: String, itemId: String, round: Int): Boolean {
        if (!itemId.matches(Regex("[A-Za-z0-9_-]{1,80}")) || round !in 0..2) return false
        return createMarker(account, "coin", scene, task, "$itemId:$round")
    }

    private fun createMarker(account: String, category: String, scene: String, task: String, coinFlag: String?): Boolean { return try {
        val file = marker(account, category, scene, task) ?: return false
        if (!directory.isDirectory && !directory.mkdirs()) return false
        if (!file.createNewFile()) {
            // 历史标记过期则清除重建，否则视为"可能已提交"拒绝
            if (expireIfStale(file) && !file.createNewFile()) return false
            if (file.exists()) return false
        }
        // Retain the marker on any I/O failure: an uncertain write must never permit submission.
        val safeCategory = category.takeIf { it in SAFE_CATEGORIES } ?: "unknown"
        val safeScene = scene.takeIf { it.matches(Regex("[0-9]{1,20}|daily|challenge")) } ?: "unknown"
        val safeTask = task.takeIf { it.matches(Regex("[0-9]{1,24}(:[0-9]{1,8})?|sign")) } ?: "unknown"
        val metadata = "v1\ncategory=$safeCategory\nscene=$safeScene\ntask=$safeTask\ncreated=${System.currentTimeMillis()}\n" +
            (coinFlag?.let { "coinFlag=$it\n" } ?: "")
        FileOutputStream(file, true).use { it.write(metadata.toByteArray(Charsets.UTF_8)); it.fd.sync() }
        true
    } catch (_: Exception) { false } }

    fun relatedCoinFlag(id: String, account: String): String? { return try {
        if (!MARKER_NAME.matches(id) || account.isBlank()) return null
        val file = File(directory, id)
        if (!file.isFile || file.length() > 512 || file.canonicalFile.parentFile != directory.canonicalFile) return null
        val lines = file.readLines(Charsets.UTF_8)
        if (lines.firstOrNull() != "v1") return null
        val fields = lines.drop(1).mapNotNull {
            val i = it.indexOf('='); if (i <= 0) null else it.substring(0, i) to it.substring(i + 1)
        }.toMap()
        if (fields["category"] != "coin") return null
        val scene = fields["scene"] ?: return null
        val task = fields["task"] ?: return null
        if (marker(account, "coin", scene, task)?.name != id) return null
        val flag = fields["coinFlag"] ?: return null
        if (!flag.matches(Regex("[A-Za-z0-9_-]{1,80}:[0-2]"))) return null
        "coin::review_pending::" + flag.replace(":", "::")
    } catch (_: Exception) { null } }

    fun hasCoinAssociation(id: String): Boolean = try {
        if (!MARKER_NAME.matches(id)) true else {
            val file = File(directory, id)
            if (!file.isFile || file.length() > 512 || file.canonicalFile.parentFile != directory.canonicalFile) true
            else file.readLines(Charsets.UTF_8).any { it.startsWith("coinFlag=") }
        }
    } catch (_: Exception) { true }

    /** Do not release legacy or redacted records when ownership cannot be proved. */
    fun belongsToAccount(id: String, account: String): Boolean = try {
        if (!MARKER_NAME.matches(id) || account.isBlank()) false else {
            val file = File(directory, id)
            if (!file.isFile || file.length() > 512 || file.canonicalFile.parentFile != directory.canonicalFile) false
            else {
                val lines = file.readLines(Charsets.UTF_8)
                val fields = lines.drop(1).mapNotNull {
                    val i = it.indexOf('='); if (i <= 0) null else it.substring(0, i) to it.substring(i + 1)
                }.toMap()
                val category = fields["category"]
                val scene = fields["scene"]
                val task = fields["task"]
                lines.firstOrNull() == "v1" && category in SAFE_CATEGORIES &&
                    scene != null && scene != "unknown" && task != null && task != "unknown" &&
                    marker(account, category!!, scene, task)?.name == id
            }
        }
    } catch (_: Exception) { false }

    /** Null means the request was not sent; all outcomes retain the marker until verified. */
    fun submitOnce(account: String, category: String, scene: String, task: String, submit: () -> String): String? {
        if (!tryBegin(account, category, scene, task)) return null
        return submit()
    }

    fun isPending(account: String, category: String, scene: String, task: String): Boolean { return try {
        val file = marker(account, category, scene, task) ?: return true
        if (directory.exists() && !directory.isDirectory) return true
        if (expireIfStale(file)) return false
        file.exists()
    } catch (_: Exception) { true } }

    /**
     * 服务端已用确凿证据（query 返回该 deliveryId 且 reachLimit）证明结算完成，
     * 此时清掉标记，避免它带着过期的 scene 永久阻断同名任务。
     * 注意：只清"确认已完成"的情形；结果未知时仍然保留标记。
     */
    fun resolveConfirmed(account: String, category: String, scene: String, task: String): Boolean { return try {
        val file = marker(account, category, scene, task) ?: return false
        !file.exists() || file.delete()
    } catch (_: Exception) { false } }

    fun resolve(account: String, category: String, scene: String, task: String): Boolean { return try {
        val file = marker(account, category, scene, task) ?: return false
        !file.exists() || file.delete()
    } catch (_: Exception) { false } }

    /** Only a still-bound running task may use its own response to clear a marker. */
    fun resolveForActiveRun(account: String, category: String, scene: String, task: String): Boolean =
        synchronized(com.mangi.taotaosign.util.maps.UserMap) {
            val users = com.mangi.taotaosign.util.maps.UserMap
            account.isNotBlank() && users.currentUid == account && TaskRunState.isRunning() &&
                TaskRunState.allowsAccount(account) && resolve(account, category, scene, task)
        }

    /** Opaque identifiers only; never expose account IDs or request credentials. */
    fun pendingIds(): List<String> {
        if (!directory.exists()) return emptyList()
        if (!directory.isDirectory) throw IOException("Pending journal is not a directory")
        val entries = directory.listFiles() ?: throw IOException("Cannot list pending journal")
        return entries.filter { it.isFile && MARKER_NAME.matches(it.name) }
            .map { it.name }.sorted()
    }

    /** Only allowlisted local metadata is returned; old or incomplete records stay anonymous. */
    fun pendingDescriptions(): List<String> = pendingIds().map { id ->
        val file = File(directory, id)
        val lines = try {
            if (file.length() > 512) emptyList() else file.readLines(Charsets.UTF_8)
        } catch (_: IOException) { emptyList() }
        if (lines.firstOrNull() != "v1") return@map "$id|历史记录|未知|未知|0"
        val fields = lines.drop(1).mapNotNull {
            val index = it.indexOf('=')
            if (index <= 0) null else it.substring(0, index) to it.substring(index + 1)
        }.toMap()
        val category = fields["category"]?.takeIf { it in SAFE_CATEGORIES } ?: "unknown"
        val scene = fields["scene"]?.takeIf { it.matches(Regex("[0-9]{1,20}|daily|challenge")) } ?: "unknown"
        val task = fields["task"]?.takeIf { it.matches(Regex("[0-9]{1,24}(:[0-9]{1,8})?|sign")) } ?: "unknown"
        val created = fields["created"]?.toLongOrNull()?.takeIf { it > 0 } ?: 0L
        "$id|$category|$scene|$task|$created"
    }

    /** Caller must first authenticate the user and ensure no request is in flight. */
    fun releaseById(id: String): Boolean = try {
        if (!MARKER_NAME.matches(id)) false else {
            val file = File(directory, id)
            file.canonicalFile.parentFile == directory.canonicalFile && file.isFile && file.delete()
        }
    } catch (_: Exception) { false }

    companion object {
        private val MARKER_NAME = Regex("[0-9a-f]{64}\\.pending")
        private val SAFE_CATEGORIES = setOf("coin", "coin-sign", "coin-award", "farm", "farm-sign", "farm-award", "d11", "d11-award")
    }
}
