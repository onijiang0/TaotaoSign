package com.mangi.taotaosign.util

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FakeJumpAuditRecord(
    val timestampMs: Long = System.currentTimeMillis(),
    val source: String,
    val mode: String,
    val board: String,
    val taskTitle: String,
    val target: String,
    val hookInstalled: Boolean,
    val intercepted: Boolean,
    val pausedDuringJump: Boolean,
    val fgBefore: String,
    val fgAfter: String,
    val stayMs: Long,
    val outcome: String
) {
    val fgUnchanged: Boolean
        get() = !pausedDuringJump && (fgBefore == fgAfter || fgBefore == "NONE" || fgAfter == "NONE")
}

data class FakeJumpAuditSummary(
    val total: Int,
    val interceptedCount: Int,
    val fgUnchangedCount: Int,
    val lastLine: String?
)

/**
 * 虚假跳转落盘审计存储：将每次虚假跳转/真实跳转/专项测试的前台状态与拦截证据写入 fake_jump.log，
 * 便于测试核查“前台未切出”及任务实际执行轨迹。
 */
object FakeJumpAuditStore {
    private val LOCK = Any()
    private const val DEFAULT_MAX_BYTES = 512L * 1024L
    private const val DEFAULT_KEEP_LINES = 300

    fun formatLine(record: FakeJumpAuditRecord): String {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.CHINA).format(Date(record.timestampMs))
        val safeTitle = sanitizeField(record.taskTitle, maxLen = 40).ifBlank { "未命名任务" }
        val safeTarget = sanitizeTarget(record.target)
        val safeFgBefore = sanitizeField(record.fgBefore, maxLen = 48).ifBlank { "NONE" }
        val safeFgAfter = sanitizeField(record.fgAfter, maxLen = 48).ifBlank { "NONE" }
        val safeSource = sanitizeField(record.source, maxLen = 24).ifBlank { "TASK" }
        val safeMode = sanitizeField(record.mode, maxLen = 24).ifBlank { "FAKE_SILENT" }
        val safeBoard = sanitizeField(record.board, maxLen = 16).ifBlank { "unknown" }
        val safeOutcome = sanitizeField(record.outcome, maxLen = 24).ifBlank { "PASS" }
        return "[$ts] source=$safeSource mode=$safeMode board=$safeBoard " +
            "task=$safeTitle target=$safeTarget hook=${record.hookInstalled} " +
            "intercepted=${record.intercepted} paused=${record.pausedDuringJump} " +
            "fg=$safeFgBefore->$safeFgAfter fgUnchanged=${record.fgUnchanged} " +
            "stay=${DurationFormatter.format(record.stayMs)} outcome=$safeOutcome"
    }

    @JvmOverloads
    fun append(
        record: FakeJumpAuditRecord,
        file: File = Files.getFakeJumpLogFile(),
        maxBytes: Long = DEFAULT_MAX_BYTES,
        keepLines: Int = DEFAULT_KEEP_LINES
    ): String {
        val line = formatLine(record)
        synchronized(LOCK) {
            val parent = file.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            file.appendText(line + "\n", Charsets.UTF_8)
            if (file.length() > maxBytes) {
                trimLocked(file, keepLines)
            }
        }
        return line
    }

    /**
     * 读取最新落盘记录（按时间倒序，最新在前，便于 UI 直接展示）。
     */
    @JvmOverloads
    fun readRecent(limit: Int = 20, file: File = Files.getFakeJumpLogFile()): List<String> {
        if (limit <= 0) return emptyList()
        synchronized(LOCK) {
            if (!file.exists() || !file.isFile) return emptyList()
            val lines = file.readLines(Charsets.UTF_8)
                .map { it.trimEnd() }
                .filter { it.isNotBlank() }
            if (lines.isEmpty()) return emptyList()
            return lines.takeLast(limit).asReversed()
        }
    }

    @JvmOverloads
    fun summarize(file: File = Files.getFakeJumpLogFile()): FakeJumpAuditSummary {
        synchronized(LOCK) {
            if (!file.exists() || !file.isFile) {
                return FakeJumpAuditSummary(0, 0, 0, null)
            }
            var total = 0
            var interceptedCount = 0
            var fgUnchangedCount = 0
            var lastLine: String? = null
            file.bufferedReader(Charsets.UTF_8).useLines { seq ->
                for (raw in seq) {
                    val line = raw.trim()
                    if (line.isEmpty()) continue
                    total++
                    if (line.contains("intercepted=true")) interceptedCount++
                    if (line.contains("fgUnchanged=true")) fgUnchangedCount++
                    lastLine = line
                }
            }
            return FakeJumpAuditSummary(total, interceptedCount, fgUnchangedCount, lastLine)
        }
    }

    private fun trimLocked(file: File, keepLines: Int) {
        val kept = file.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() }
            .takeLast(keepLines.coerceAtLeast(1))
        val text = if (kept.isEmpty()) "" else kept.joinToString("\n") + "\n"
        val temp = File(file.parentFile ?: return, "${file.name}.tmp")
        temp.writeText(text, Charsets.UTF_8)
        if (!temp.renameTo(file)) {
            file.writeText(text, Charsets.UTF_8)
            temp.delete()
        }
    }

    private fun sanitizeField(value: String, maxLen: Int): String {
        val normalized = value
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace('\t', ' ')
            .trim()
        return if (normalized.length > maxLen) normalized.take(maxLen) else normalized
    }

    private fun sanitizeTarget(rawTarget: String): String {
        val cleaned = sanitizeField(rawTarget, maxLen = 128)
        val noQuery = cleaned.substringBefore('?')
        return noQuery.ifBlank { "跳转目标" }
    }
}
