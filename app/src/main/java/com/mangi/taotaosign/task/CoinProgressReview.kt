package com.mangi.taotaosign.task

import kotlinx.serialization.json.*

/** 服务端进度与奖励到账是不同证据；此处不推断到账金额。 */
internal object CoinProgressReview {
    enum class Result { ADVANCED, COMPLETE, UNCONFIRMED }

    private fun progress(response: String, deliveryId: String): JsonObject? {
        if (deliveryId.isBlank()) return null
        val root = try { Json.parseToJsonElement(response) as? JsonObject } catch (_: Exception) { null } ?: return null
        val ret = root["ret"] as? JsonArray
        if (root.containsKey("ret") && (ret == null || ret.isEmpty() || ret.any {
                val value = (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull
                value == null || !(value.equals("SUCCESS", true) || value.startsWith("SUCCESS::", true))
            })) return null
        val data = root["data"] as? JsonObject ?: return null
        val error = (data["errorCode"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (error.isNotEmpty() && !error.equals("success", true)) return null
        if ((data["isSuccess"] as? JsonPrimitive)?.booleanOrNull == false) return null
        if (ret == null && !error.equals("success", true) && (data["isSuccess"] as? JsonPrimitive)?.booleanOrNull != true) return null
        val model = data["model"]
        val models = when (model) {
            is JsonObject -> listOf(model)
            is JsonArray -> model.mapNotNull { it as? JsonObject }
            else -> emptyList()
        }
        val matching = models.filter { item ->
            val params = item["taskParams"] as? JsonObject
            val parameterId = (params?.get("deliveryId") as? JsonPrimitive)?.contentOrNull
            val itemId = (item["id"] as? JsonPrimitive)?.contentOrNull
            parameterId == deliveryId || (parameterId.isNullOrEmpty() && itemId == deliveryId)
        }
        return matching.singleOrNull()?.get("progress") as? JsonObject
    }

    fun baseline(response: String, deliveryId: String): Int? =
        (progress(response, deliveryId)?.get("times") as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }

    fun classify(response: String, deliveryId: String, before: Int?): Result {
        val progress = progress(response, deliveryId) ?: return Result.UNCONFIRMED
        if ((progress["reachLimit"] as? JsonPrimitive)?.booleanOrNull == true) return Result.COMPLETE
        val times = (progress["times"] as? JsonPrimitive)?.intOrNull
        return if (before != null && times != null && times > before) Result.ADVANCED else Result.UNCONFIRMED
    }
}
