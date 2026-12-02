package com.mangi.taotaosign.hook.rpc.debug

import kotlinx.serialization.json.*

/** 只输出允许的进度字段，不输出原始响应、凭据或请求参数。 */
object D11ReadOnlyProgress {
    private val allowedStatuses = setOf("ACCEPTED", "COMPLETE", "CURRENT_COMPLETE", "AWARDING", "AWARDED", "RECEIVED", "FINISHED", "NOT_COMPLETE")
    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.value(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.number(key: String) = value(key)?.toIntOrNull()?.takeIf { it >= 0 }?.toString() ?: "未知"

    fun summarize(raw: String): List<String> {
        if (raw.isBlank() || raw.trim() == "null") return listOf("查询失败：空响应")
        val root = try { Json.parseToJsonElement(raw) as? JsonObject } catch (_: Exception) { null }
            ?: return listOf("查询失败：响应格式无法解析")
        val ret = (root["ret"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        if (ret.isNotEmpty() && ret.none { it.startsWith("SUCCESS") }) return listOf("查询失败：接口报错")
        val data = root.obj("data") ?: return listOf("查询失败：缺少业务数据")
        val error = data.value("errorCode")
        if (!error.isNullOrBlank() && !error.equals("success", true)) return listOf("查询失败：接口业务报错")
        val model = data["model"] as? JsonArray ?: return listOf("查询失败：缺少任务列表")
        if (model.isEmpty()) return listOf("查询成功：任务列表为空")
        val lines = mutableListOf("场景服务端 finishCount=${data.number("finishCount")}（原字段，含义待核实）；活动项 ${model.size} 个")
        model.forEachIndexed { index, element ->
            val item = element as? JsonObject ?: return@forEachIndexed
            val assets = item.obj("assets")
            val title = sequenceOf(assets?.value("title"), assets?.obj("extra")?.obj("tmplData")?.value("title"), assets?.value("desc"))
                .firstOrNull { !it.isNullOrBlank() }?.replace(Regex("[\\r\\n\\p{Cntrl}]"), " ")?.take(80) ?: "活动项${index + 1}"
            val progress = item.obj("progress")
            val times = progress?.number("times") ?: "未知"
            val max = progress?.number("maxTimes") ?: "未知"
            val taskId = item.obj("taskParams")?.value("deliveryId")
                ?.takeIf { it.matches(Regex("[0-9]{1,24}")) } ?: "未知"
            lines.add("任务[$title] 进度 $times/$max | ID=$taskId")
            (item["subList"] as? JsonArray)?.forEachIndexed { tierIndex, tierElement ->
                val tier = tierElement as? JsonObject ?: return@forEachIndexed
                val status = tier.value("status")?.takeIf { it in allowedStatuses } ?: "未知"
                val reached = tier.obj("progress")?.value("reachLimit")?.takeIf { it == "true" || it == "false" } ?: "未知"
                lines.add("  第${tierIndex + 1}档 门槛=${tier.number("awardThreshold")} 状态=$status reachLimit=$reached")
            }
        }
        return lines
    }
}
