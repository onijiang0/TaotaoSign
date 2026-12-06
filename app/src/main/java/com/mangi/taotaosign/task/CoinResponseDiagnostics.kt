package com.mangi.taotaosign.task

import kotlinx.serialization.json.*

/** Describe response shape without logging server-supplied values or field names. */
internal object CoinResponseDiagnostics {
    private val SAFE_RET_CODES = setOf(
        "ANDROID_SYS_NETWORK_ERROR",
        "ANDROID_SYS_NO_NETWORK",
        "ANDROID_SYS_NETWORK_TIMEOUT",
        "FAIL_SYS_NETWORK_ERROR",
        "FAIL_SYS_NO_NETWORK",
        "FAIL_SYS_NETWORK_TIMEOUT",
        "FAIL_SYS_SESSION_EXPIRED",
        "FAIL_SYS_ILLEGAL_ACCESS"
    )

    fun describe(response: String, parsed: Int): String = describe(response, parsed, null)

    fun describe(response: String, parsed: Int, retCode: String?): String {
        if (response.isBlank() || response.trim() == "null") {
            val safe = retCode?.takeIf { it in SAFE_RET_CODES }
            return if (safe != null) "无响应（$safe）" else "无响应（空内容或 null）"
        }
        val root = try { Json.parseToJsonElement(response) as? JsonObject } catch (_: Exception) { null }
            ?: return "响应格式无效"
        val ret = root["ret"] as? JsonArray
        val statuses = ret?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
        if (statuses.any { it.startsWith("FAIL", ignoreCase = true) }) return "接口报错"
        val data = root["data"]
        if (data == null || data is JsonNull) return "数据为空"
        val obj = data as? JsonObject ?: return "解析不匹配：data 类型不是对象"
        val errorCode = (obj["errorCode"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (errorCode.isNotEmpty() && !errorCode.equals("success", true) && errorCode != "0") return "业务报错"
        if (parsed > 0) return "已解析：${parsed} 项"
        val model = obj["model"]
        if (model is JsonArray && model.isEmpty()) return "列表为空"
        if (model == null || model is JsonNull) {
            return if (obj.isEmpty()) "数据为空" else "解析不匹配：缺少 model"
        }
        return "解析不匹配：model 类型或内容不符合预期"
    }
}
