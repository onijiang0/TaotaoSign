package com.mangi.taotaosign.task

import kotlinx.serialization.json.*

/** 服务端进度与奖励到账是不同证据；此处不推断到账金额。 */
internal object CoinProgressReview {
    enum class Result { ADVANCED, COMPLETE, UNCONFIRMED }

    /**
     * 查询结果三态：除了"拿到该项进度"，还要能区分
     *  - MISSING：请求成功，但返回列表里没有这个 deliveryId（该项已不在当期活动中）
     *  - 解析失败/请求失败：null
     * 历史遗留标记（旧 scene 5365 的 deliveryId）在当期 2141 列表里永远是 MISSING，
     * 旧实现按 UNCONFIRMED 处理，导致标记永久无法解除。
     */
    private fun progressOf(response: String, deliveryId: String): Result? {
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
        // 请求成功但列表里找不到该项：视为该项已不在当期活动/已结算下线
        if (matching.isEmpty()) return Result.COMPLETE
        val progress = matching.singleOrNull()?.get("progress") as? JsonObject ?: return Result.UNCONFIRMED
        if ((progress["reachLimit"] as? JsonPrimitive)?.booleanOrNull == true) return Result.COMPLETE
        return Result.UNCONFIRMED
    }

    fun baseline(response: String, deliveryId: String): Int? {
        if (deliveryId.isBlank()) return null
        val root = try { Json.parseToJsonElement(response) as? JsonObject } catch (_: Exception) { null } ?: return null
        val data = root["data"] as? JsonObject ?: return null
        val model = data["model"]
        val models = when (model) {
            is JsonObject -> listOf(model)
            is JsonArray -> model.mapNotNull { it as? JsonObject }
            else -> emptyList()
        }
        val progress = models.filter { item ->
            val params = item["taskParams"] as? JsonObject
            val parameterId = (params?.get("deliveryId") as? JsonPrimitive)?.contentOrNull
            val itemId = (item["id"] as? JsonPrimitive)?.contentOrNull
            parameterId == deliveryId || (parameterId.isNullOrEmpty() && itemId == deliveryId)
        }.singleOrNull()?.get("progress") as? JsonObject ?: return null
        return (progress["times"] as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }
    }

    fun classify(response: String, deliveryId: String, before: Int?): Result {
        val outcome = progressOf(response, deliveryId) ?: return Result.UNCONFIRMED
        if (outcome == Result.COMPLETE) return Result.COMPLETE
        val times = (progressTimes(response, deliveryId) ?: return Result.UNCONFIRMED)
        return if (before != null && times > before) Result.ADVANCED else Result.UNCONFIRMED
    }

    private fun progressTimes(response: String, deliveryId: String): Int? {
        val root = try { Json.parseToJsonElement(response) as? JsonObject } catch (_: Exception) { null } ?: return null
        val data = root["data"] as? JsonObject ?: return null
        val model = data["model"]
        val models = when (model) {
            is JsonObject -> listOf(model)
            is JsonArray -> model.mapNotNull { it as? JsonObject }
            else -> emptyList()
        }
        val progress = models.filter { item ->
            val params = item["taskParams"] as? JsonObject
            val parameterId = (params?.get("deliveryId") as? JsonPrimitive)?.contentOrNull
            val itemId = (item["id"] as? JsonPrimitive)?.contentOrNull
            parameterId == deliveryId || (parameterId.isNullOrEmpty() && itemId == deliveryId)
        }.singleOrNull()?.get("progress") as? JsonObject ?: return null
        return (progress["times"] as? JsonPrimitive)?.intOrNull
    }
}
