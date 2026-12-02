package com.mangi.taotaosign.task

internal object CoinBonusDiagnostics {
    fun failureMessage(total: Int, matched: Int): String? = when {
        total == 0 -> "累计奖励复查失败：查询响应未解析出任务列表（列表为空）"
        matched == 0 -> "累计奖励复查失败：任务列表有 ${total} 项，但未匹配到累计奖励项"
        else -> null
    }
}
