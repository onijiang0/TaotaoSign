package com.mangi.taotaosign.ui

/** A pending marker is created before submission and contains no outcome evidence. */
object PendingRecordPresentation {
    data class Row(
        val id: String, val category: String, val scene: String, val task: String,
        val timestamp: Long, val status: String, val reason: String, val canRelease: Boolean,
        val request: String = "待确认", val progress: String = "待确认", val credit: String = "待确认"
    )

    fun parse(entry: String): Row? {
        val parts = entry.split('|')
        if (parts.isEmpty() || parts[0].isBlank()) return null
        val id = parts[0]
        val owned = parts.getOrNull(5) == "owned" && id.matches(Regex("[0-9a-f]{64}\\.pending"))
        val category = when (parts.getOrNull(1)) {
            "coin" -> "淘金币浏览"; "coin-sign" -> "淘金币签到"; "coin-award" -> "淘金币领奖"
            "farm" -> "农场浏览"; "farm-sign" -> "农场签到/礼包"; "farm-award" -> "农场领奖"
            "d11" -> "双11浏览"; "d11-award" -> "双11领奖"; else -> "历史/未知记录"
        }
        return Row(id, category, parts.getOrNull(2).orEmpty(), parts.getOrNull(3).orEmpty(),
            parts.getOrNull(4)?.toLongOrNull() ?: 0L,
            if (owned) "等待服务端确认" else "需人工处理",
            if (owned) "上次操作结果未确认：记录可能在发出请求前创建，当前没有自动查询；不会因等待过久自动重发。"
            else "无法确认归属或记录信息不完整，暂不能安全解除。请核对当前账号和淘宝明细，保留记录并联系维护人员处理。",
            owned)
    }
}
