package com.mangi.taotaosign.task

import kotlinx.serialization.json.*
import java.util.Locale

/** 服务端进度与奖励到账是不同证据；此处不推断到账金额。 */
internal object CoinProgressReview {
    enum class Result { ADVANCED, COMPLETE, UNCONFIRMED }

    private val COMPLETED_STATUSES = setOf("COMPLETE", "CURRENT_COMPLETE", "FINISHED", "AWARDED", "RECEIVED")

    private fun parseSuccessModels(response: String): List<JsonObject>? {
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
        return when (model) {
            is JsonObject -> listOf(model)
            is JsonArray -> model.mapNotNull { it as? JsonObject }
            else -> null
        }
    }

    private fun matchesDeliveryId(item: JsonObject, deliveryId: String): Boolean {
        val params = item["taskParams"] as? JsonObject
        val parameterId = (params?.get("deliveryId") as? JsonPrimitive)?.contentOrNull
        val itemId = (item["id"] as? JsonPrimitive)?.contentOrNull
        return parameterId == deliveryId || (parameterId.isNullOrEmpty() && itemId == deliveryId)
    }

    private fun isTrueFlag(primitive: JsonPrimitive?): Boolean {
        if (primitive == null) return false
        return primitive.booleanOrNull == true || primitive.contentOrNull.equals("true", ignoreCase = true)
    }

    private fun hasRemainingRounds(progress: JsonObject?): Boolean {
        if (progress == null || isTrueFlag(progress["reachLimit"] as? JsonPrimitive)) return false
        val times = (progress["times"] as? JsonPrimitive)?.intOrNull
        val maxTimes = (progress["maxTimes"] as? JsonPrimitive)?.intOrNull
        val needTimes = (progress["needTimes"] as? JsonPrimitive)?.intOrNull
        return (maxTimes != null && maxTimes > 0 && times != null && times < maxTimes) ||
            (needTimes != null && needTimes > 0)
    }

    private fun progressOf(response: String, deliveryId: String): Result? {
        if (deliveryId.isBlank()) return null
        val models = parseSuccessModels(response) ?: return null
        val item = models.filter { matchesDeliveryId(it, deliveryId) }.singleOrNull() ?: return Result.UNCONFIRMED
        val progress = item["progress"] as? JsonObject
        val remaining = hasRemainingRounds(progress)
        if (progress != null) {
            if (isTrueFlag(progress["reachLimit"] as? JsonPrimitive)) return Result.COMPLETE
            if (remaining) return Result.UNCONFIRMED
            val status = (progress["status"] as? JsonPrimitive)?.contentOrNull?.uppercase(Locale.ROOT)
            if (status != null && status in COMPLETED_STATUSES) return Result.COMPLETE
        }
        if (!remaining && isTrueFlag(item["complete"] as? JsonPrimitive)) return Result.COMPLETE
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
        val progress = models.filter { matchesDeliveryId(it, deliveryId) }.singleOrNull()?.get("progress") as? JsonObject ?: return null
        return (progress["times"] as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }
    }

    fun classify(response: String, deliveryId: String, before: Int?): Result {
        val outcome = progressOf(response, deliveryId) ?: return Result.UNCONFIRMED
        if (outcome == Result.COMPLETE) return Result.COMPLETE
        val times = (progressTimes(response, deliveryId) ?: return Result.UNCONFIRMED)
        return if (before != null && times > before) Result.ADVANCED else Result.UNCONFIRMED
    }

    /**
     * 结合列表消失判定最终轮次完成：淘宝在 0/1 或 2/3->3/3 达上限后会把该任务从 scene.query 列表移除。
     * 仅在响应明确成功且 data.model 为非空任务数组、且该 deliveryId 已不在数组中时判定为 COMPLETE。
     */
    fun classifyWithListRemoval(response: String, deliveryId: String, before: Int?, maxTimes: Int?): Result {
        val direct = classify(response, deliveryId, before)
        if (direct != Result.UNCONFIRMED) return direct
        if (deliveryId.isBlank() || before == null || maxTimes == null || maxTimes <= 0 || before + 1 < maxTimes) {
            return Result.UNCONFIRMED
        }
        val root = try { Json.parseToJsonElement(response) as? JsonObject } catch (_: Exception) { null } ?: return Result.UNCONFIRMED
        val data = root["data"] as? JsonObject ?: return Result.UNCONFIRMED
        val modelArray = data["model"] as? JsonArray ?: return Result.UNCONFIRMED
        if (modelArray.isEmpty()) return Result.UNCONFIRMED
        val models = parseSuccessModels(response) ?: return Result.UNCONFIRMED
        if (models.isEmpty()) return Result.UNCONFIRMED
        val stillPresent = models.any { matchesDeliveryId(it, deliveryId) }
        return if (!stillPresent) Result.COMPLETE else Result.UNCONFIRMED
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
