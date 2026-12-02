package com.mangi.taotaosign.ui

/** 只接受当前查询的回执，忽略超时后的迟到结果。 */
class D11ProgressState {
    private var requestId: String? = null
    private var submittedTask: String? = null
    private var submittedAt: Long = 0
    val loading: Boolean get() = requestId != null
    var message: String = ""
        private set

    fun singleSubmitted(taskId: String, now: Long) {
        requestId = null
        submittedTask = taskId
        submittedAt = now
        message = "单项请求已提交，旧列表已失效；如需再次运行，请刷新任务列表并重新选择。"
    }

    fun singleStartFailed(taskId: String, reason: String): Boolean {
        if (submittedTask != taskId) return false
        submittedTask = null
        message = "未能确认任务启动：$reason。请刷新列表后重新选择；不会自动重发。"
        return true
    }

    fun observeSingleStatus(taskId: String, state: String, detail: String, updatedAt: Long): Boolean {
        if (taskId != submittedTask || updatedAt <= submittedAt || state != "FAILED" || detail != "Failed: D11_SNAPSHOT_STALE") return false
        submittedTask = null
        requestId = null
        message = "任务内容已变化，请刷新并重新选择；本次未执行任务。"
        return true
    }

    fun begin(id: String): Boolean {
        if (requestId != null || id.isBlank()) return false
        submittedTask = null
        requestId = id
        message = "正在查询双11任务状态…"
        return true
    }

    fun complete(id: String, result: String): Boolean {
        if (requestId != id) return false
        requestId = null
        message = result.ifBlank { "查询失败：回执为空" }
        return true
    }
}
