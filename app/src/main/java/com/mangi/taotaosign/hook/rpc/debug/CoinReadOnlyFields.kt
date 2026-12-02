package com.mangi.taotaosign.hook.rpc.debug

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Only emits preselected fields; unknown server text and identifiers stay private. */
internal object CoinReadOnlyFields {
    private val integer = Regex("-?[0-9]{1,12}")
    private val timestamp = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}(?: [0-9]{2}:[0-9]{2}:[0-9]{2})?")
    private val names = setOf("淘金币签到", "任务金币奖励")

    @JvmStatic
    fun summarize(kind: String, response: String): String {
        val root = try { Json.parseToJsonElement(response) as? JsonObject } catch (_: Exception) { null }
            ?: return "查询失败：响应为空或格式无效"
        val ret = (root["ret"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        if (ret == null || ret.none { it == "SUCCESS" || it.startsWith("SUCCESS::") } ||
            ret.any { it.startsWith("FAIL") }) return "查询失败：响应状态未确认"
        val data = root["data"] as? JsonObject ?: return "查询失败：业务数据缺失"
        return when (kind) {
            "balance" -> {
                val amount = ((data["model"] as? JsonObject)?.get("coinAmount") as? JsonPrimitive)?.contentOrNull ?: ""
                if (integer.matches(amount) && !amount.startsWith("-")) "coinAmount=$amount"
                else "余额字段缺失或无效"
            }
            "details" -> {
                val list = data["userDetailList"] as? JsonArray ?: return "明细列表缺失或无效"
                if (list.isEmpty()) return "明细列表为空"
                (0 until minOf(list.size, 30)).map { index ->
                    val item = list[index] as? JsonObject
                    val amount = (item?.get("amount") as? JsonPrimitive)?.contentOrNull?.takeIf { integer.matches(it) } ?: "未知"
                    val name = (item?.get("ruleCodeName") as? JsonPrimitive)?.contentOrNull?.takeIf { it in names } ?: "其他类型"
                    val time = (item?.get("gmtCreate") as? JsonPrimitive)?.contentOrNull?.takeIf { timestamp.matches(it) } ?: "未知"
                    "明细 ${index + 1}: 金额=$amount 名称=$name 时间=$time"
                }.joinToString("\n")
            }
            else -> "查询失败：不支持的类型"
        }
    }
}
