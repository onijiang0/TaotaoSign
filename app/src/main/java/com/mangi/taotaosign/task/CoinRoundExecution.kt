package com.mangi.taotaosign.task

/** Preserve the end-of-round bonus check while exposing a failed task-list query. */
internal object CoinRoundExecution {
    suspend fun run(query: suspend () -> Boolean, recheck: suspend () -> Unit, failures: TaskFailureSummary = TaskFailureSummary()) {
        val querySucceeded = query()
        recheck()
        check(querySucceeded) { "淘金币任务列表查询失败" }
        failures.throwIfFailed()
    }
}
