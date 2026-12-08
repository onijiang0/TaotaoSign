package com.mangi.taotaosign.ui

import com.mangi.taotaosign.task.customTasks.CustomTask

data class D11ProgressRow(val kind: String, val title: String, val detail: String = "", val token: String? = null, val taskId: String? = null, val entryType: String? = null, val reason: String? = null)

/** 将安全摘要拆成独立行；无法识别的内容原样展示，不能静默丢失。 */
object D11ProgressList {
    fun pinnedNotice(message: String): String? = message.takeIf {
        it == "任务内容已变化，请刷新并重新选择；本次未执行任务。"
    }
    fun canRun(row: D11ProgressRow): Boolean {
        if (row.kind != "task" || row.token == null || row.taskId == null || entry(row) == null) return false
        val match = Regex("^(\\d+)/(\\d+)$").matchEntire(row.detail) ?: return false
        val count = match.groupValues[1].toLongOrNull() ?: return false
        val max = match.groupValues[2].toLongOrNull() ?: return false
        return max > 0 && count < max
    }
    fun entry(row: D11ProgressRow): CustomTask? =
        if (row.entryType == "浏览" || row.entryType == "虚假跳转") CustomTask.D11_SINGLE_SELECTED else browseEntry(row.title)
    fun browseEntry(title: String): CustomTask? = when (title) {
        "好物沉浸看" -> CustomTask.D11_SINGLE_GOODS
        "好物随心逛" -> CustomTask.D11_SINGLE_WANDER
        else -> null
    }
    private val task = Regex("^任务\\[(.*)] 进度 (.*)$")
    private val tier = Regex("^(第\\d+档) 门槛=(\\S+) 状态=(\\S+) reachLimit=(\\S+)$")

    fun parse(message: String): List<D11ProgressRow> {
        val lines = message.lines().map { it.trim() }.filter { it.isNotEmpty() }
        return lines.mapIndexed { index, line ->
            val taskMatch = task.matchEntire(line)
            val tierMatch = tier.matchEntire(line)
            when {
                taskMatch != null -> {
                    val original = taskMatch.groupValues[1]
                    val hasTiers = lines.getOrNull(index + 1)?.let { tier.matches(it) } == true
                    val title = if (hasTiers && original.matches(Regex("活动项\\d+"))) "累计奖励" else original
                    val parts = taskMatch.groupValues[2].split(" | ")
                    val token = parts.drop(1).firstOrNull { it.startsWith("入口=") }?.substringAfter('=')
                        ?.takeIf { it.matches(Regex("[0-9a-f-]{36}")) }
                    val taskId = parts.drop(1).firstOrNull { it.startsWith("ID=") }?.substringAfter('=')
                        ?.takeIf { it.matches(Regex("[0-9]{1,24}")) }
                    val entryType = parts.drop(1).firstOrNull { it.startsWith("类型=") }?.substringAfter('=')
                    val reason = parts.drop(1).firstOrNull { it.startsWith("原因=") }?.substringAfter('=')
                    D11ProgressRow("task", title, parts[0], token, taskId, entryType, reason)
                }
                tierMatch != null -> D11ProgressRow("tier", tierMatch.groupValues[1],
                    "门槛 ${tierMatch.groupValues[2]} · 状态 ${tierMatch.groupValues[3]} · reachLimit ${tierMatch.groupValues[4]}")
                line.startsWith("场景服务端 ") -> D11ProgressRow("summary", line)
                else -> D11ProgressRow("message", line)
            }
        }
    }
}
