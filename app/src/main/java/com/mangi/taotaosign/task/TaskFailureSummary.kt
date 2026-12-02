package com.mangi.taotaosign.task

/** Keeps processing independent steps while reporting known failures to the scheduler. */
internal class TaskFailureSummary {
    private var count = 0
    private var specificReason: String? = null

    fun record() { count++ }
    fun record(reason: String) { count++; if (reason == D11SingleSelection.SNAPSHOT_STALE) specificReason = reason }

    fun throwIfFailed() {
        check(count == 0) { specificReason ?: "本轮有 $count 项操作失败，详情见任务日志" }
    }
}
