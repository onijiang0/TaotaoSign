package com.mangi.taotaosign.hook.rpc.debug

import kotlinx.serialization.json.*

/** Presents only identifiers and progress actually supplied in the task-list response. */
internal object ActivityTaskList {
    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.value(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

    fun summarize(raw: String): List<String> {
        val root = try { Json.parseToJsonElement(raw) as? JsonObject } catch (_: Exception) { null }
            ?: return listOf("查询失败：响应为空或格式无效")
        val ret = root["ret"] as? JsonArray ?: return listOf("查询失败：缺少响应状态")
        if (ret.isEmpty() || ret.any {
            val code = (it as? JsonPrimitive)?.contentOrNull
            code == null || !(code == "SUCCESS" || code.startsWith("SUCCESS::"))
        }) return listOf("查询失败：接口返回错误")
        val data = root.obj("data") ?: return listOf("查询失败：缺少业务数据")
        if ((data["isSuccess"] as? JsonPrimitive)?.booleanOrNull == false) return listOf("查询失败：业务状态异常")
        val error = data.value("errorCode")
        if (!error.isNullOrBlank() && error != "0" && !error.equals("success", true)) return listOf("查询失败：业务状态异常")
        val models = when (val model = data["model"]) {
            is JsonObject -> listOf(model)
            is JsonArray -> {
                if (model.any { it !is JsonObject }) return listOf("查询失败：任务列表格式无效")
                model.map { it as JsonObject }
            }
            else -> return listOf("查询失败：缺少任务列表")
        }
        if (models.isEmpty()) return listOf("查询成功：任务列表为空")
        return models.map { item ->
            val assets = item.obj("assets")
            val title = sequenceOf(assets?.value("title"), assets?.value("desc"))
                .firstOrNull { !it.isNullOrBlank() }?.replace(Regex("[\\r\\n\\p{Cntrl}|]"), " ")?.take(80) ?: "名称未知"
            val taskId = (item.obj("taskParams")?.value("deliveryId") ?: item.value("id"))
                ?.takeIf { it.matches(Regex("[0-9]{1,24}")) } ?: "未知"
            val progress = item.obj("progress")
            fun number(key: String) = progress?.value(key)?.toIntOrNull()?.takeIf { it >= 0 }?.toString() ?: "未知"
            "任务[$title] 进度 ${number("times")}/${number("maxTimes")} | ID=$taskId"
        }
    }
}
