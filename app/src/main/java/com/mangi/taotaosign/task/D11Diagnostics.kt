package com.mangi.taotaosign.task

import kotlinx.serialization.json.*

/** Diagnostic categories only; never include raw response or credential values. */
internal object D11Diagnostics {
    fun canContinueAfterSettlement(before: Int?, after: Int?): Boolean =
        before != null && before >= 0 && after != null && after > before

    fun shouldStopOnMissingResponse(value: String): Boolean = value.isBlank() || value.trim() == "null"

    fun shouldStopOnStartError(value: String): Boolean =
        response(value) != "业务状态成功（未确认到账）"

    fun response(value: String): String {
        if (value.isBlank() || value.trim() == "null") return "无响应（空内容或 null）"
        val root = try { Json.parseToJsonElement(value) as? JsonObject } catch (_: Exception) { null }
            ?: return "响应格式无效"
        val ret = root["ret"] as? JsonArray
        if (ret?.any { (it as? JsonPrimitive)?.contentOrNull?.startsWith("FAIL", true) == true } == true) return "接口报错"
        val data = root["data"]
        if (data == null || data is JsonNull) return "数据为空"
        val obj = data as? JsonObject ?: return "数据类型不匹配"
        val code = (obj["errorCode"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return when {
            code.isEmpty() -> "缺少业务状态"
            code.equals("success", true) || code == "0" -> "业务状态成功（未确认到账）"
            else -> "业务报错（详情未记录）"
        }
    }

    fun credentials(oldImpl: String, oldToken: String, impl: String, token: String): String {
        fun state(old: String, current: String) = when {
            current.isBlank() -> "缺失"
            old != current -> "存在、已更新"
            else -> "存在、未变化"
        }
        return "implId=${state(oldImpl, impl)}；fromToken=${state(oldToken, token)}"
    }
}
