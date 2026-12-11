package com.mangi.taotaosign.task

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Extracts configured (expected) and confirmed (server-credited) reward payloads
 * from Taobao Pentaprism / Coin / Farm MTOP JSON responses.
 */
internal object RewardReceiptExtractor {

    data class SettledReward(
        val amount: String,
        val numericAmount: Long?,
        val unit: String,
        val isConfirmedSent: Boolean,
        val rawTimeMs: Long?
    )

    data class ConfiguredReward(
        val amount: String,
        val numericAmount: Long?,
        val unit: String
    )

    private val jsonParser = Json { ignoreUnknownKeys = true }

    fun extractSettledFromResponse(
        response: String,
        deliveryId: String? = null,
        defaultUnit: String = "淘金币",
        minTimeMs: Long = 0L
    ): SettledReward? {
        if (response.isBlank()) return null
        val root = try {
            jsonParser.parseToJsonElement(response) as? JsonObject
        } catch (_: Throwable) {
            null
        } ?: return null
        val data = root["data"] as? JsonObject ?: return null

        val candidateModels = collectCandidateModels(data, deliveryId)
        for (model in candidateModels) {
            extractFromRewardsArray(model["rewards"] as? JsonArray, defaultUnit, minTimeMs)?.let { return it }
            extractFromRewardsArray(model["rewardList"] as? JsonArray, defaultUnit, minTimeMs)?.let { return it }
        }
        extractFromRewardsArray(data["rewards"] as? JsonArray, defaultUnit, minTimeMs)?.let { return it }
        extractFromRewardsArray(data["rewardList"] as? JsonArray, defaultUnit, minTimeMs)?.let { return it }
        return null
    }

    fun extractSignReward(
        response: String,
        defaultUnit: String = "淘金币"
    ): SettledReward? {
        extractSettledFromResponse(response, null, defaultUnit, 0L)?.let { return it }
        if (response.isBlank()) return null
        val root = try {
            jsonParser.parseToJsonElement(response) as? JsonObject
        } catch (_: Throwable) {
            null
        } ?: return null
        val data = root["data"] as? JsonObject ?: return null
        val modelObj = data["model"] as? JsonObject

        val candidateObjects = listOfNotNull(data, modelObj)
        val amountKeys = listOf("rewardAmount", "coinAmount", "coinBallNum", "signReward", "amount")
        for (obj in candidateObjects) {
            for (key in amountKeys) {
                val raw = obj[key]?.asCleanString() ?: continue
                val numeric = raw.toLongOrNull()
                if (numeric != null && numeric > 0L) {
                    return SettledReward(
                        amount = raw,
                        numericAmount = numeric,
                        unit = defaultUnit,
                        isConfirmedSent = true,
                        rawTimeMs = null
                    )
                }
            }
        }
        return null
    }

    fun extractConfiguredFromTaskJson(
        taskJson: String,
        defaultUnit: String = "淘金币"
    ): ConfiguredReward? {
        if (taskJson.isBlank()) return null
        val taskObj = try {
            jsonParser.parseToJsonElement(taskJson) as? JsonObject
        } catch (_: Throwable) {
            null
        } ?: return null
        val rewards = (taskObj["rewards"] as? JsonArray) ?: (taskObj["rewardList"] as? JsonArray)
        if (rewards != null) {
            for (elem in rewards) {
                val rewardObj = elem as? JsonObject ?: continue
                val result = rewardObj["result"] as? JsonObject ?: continue
                val amountStr = pickFirstPositiveAmount(
                    result,
                    listOf("displayFinalCount", "finalCount", "displayMaxCount", "maxCount", "baseCount", "amount")
                ) ?: continue
                val unit = resolveUnit(result, defaultUnit)
                return ConfiguredReward(
                    amount = amountStr,
                    numericAmount = amountStr.toLongOrNull(),
                    unit = unit
                )
            }
        }
        return null
    }

    fun formatSettlementTail(
        settled: SettledReward?,
        expected: ConfiguredReward? = null
    ): String {
        if (settled != null && settled.isConfirmedSent) {
            val expNum = expected?.numericAmount
            val actNum = settled.numericAmount
            return if (expNum != null && actNum != null && expNum > actNum) {
                "实际到账 +${settled.amount} ${settled.unit}（面板标注 ${expected.amount} ${expected.unit}）"
            } else {
                "实际到账 +${settled.amount} ${settled.unit}"
            }
        }
        return "响应未返回具体到账数，实际入账请以淘宝明细为准"
    }

    private fun collectCandidateModels(data: JsonObject, deliveryId: String?): List<JsonObject> {
        val allModels = mutableListOf<JsonObject>()
        when (val m = data["model"]) {
            is JsonObject -> allModels.add(m)
            is JsonArray -> m.mapNotNullTo(allModels) { it as? JsonObject }
            else -> Unit
        }
        if (allModels.isEmpty() || deliveryId.isNullOrBlank()) return allModels

        val matched = allModels.firstOrNull { item ->
            val tp = item["taskParams"] as? JsonObject
            tp?.get("deliveryId")?.asCleanString() == deliveryId ||
                item["id"]?.asCleanString() == deliveryId
        }
        return if (matched != null) {
            listOf(matched) + allModels.filter { it !== matched }
        } else {
            allModels
        }
    }

    private fun extractFromRewardsArray(
        rewards: JsonArray?,
        defaultUnit: String,
        minTimeMs: Long
    ): SettledReward? {
        if (rewards == null) return null
        for (elem in rewards) {
            val rewardObj = elem as? JsonObject ?: continue
            val errorCode = rewardObj["errorCode"]?.asCleanString().orEmpty()
            val success = (rewardObj["success"] as? JsonPrimitive)?.booleanOrNull == true ||
                rewardObj["success"]?.asCleanString().equals("true", true)
            val win = (rewardObj["win"] as? JsonPrimitive)?.booleanOrNull == true ||
                rewardObj["win"]?.asCleanString().equals("true", true)
            val confirmedSent = errorCode.equals("SENT", true) || (success && win)
            if (!confirmedSent) continue

            val rawTime = rewardObj["time"]?.asLongOrNull()
            if (minTimeMs > 0L && rawTime != null && rawTime < minTimeMs - 5_000L) {
                continue
            }

            val result = rewardObj["result"] as? JsonObject ?: continue
            val amountStr = pickFirstPositiveAmount(
                result,
                listOf("finalCount", "displayFinalCount", "amount", "baseCount")
            ) ?: continue
            val unit = resolveUnit(result, defaultUnit)
            return SettledReward(
                amount = amountStr,
                numericAmount = amountStr.toLongOrNull(),
                unit = unit,
                isConfirmedSent = true,
                rawTimeMs = rawTime
            )
        }
        return null
    }

    private fun pickFirstPositiveAmount(obj: JsonObject, keys: List<String>): String? {
        for (key in keys) {
            val raw = obj[key]?.asCleanString() ?: continue
            val num = raw.toLongOrNull()
            if (num != null) {
                if (num > 0L) return raw
            } else if (raw != "0" && raw.isNotBlank()) {
                return raw
            }
        }
        return null
    }

    private fun resolveUnit(result: JsonObject, defaultUnit: String): String {
        val unit = result["unit"]?.asCleanString().orEmpty()
        if (unit.isNotBlank()) return unit
        return when (result["type"]?.asCleanString()?.lowercase()) {
            "coin" -> "淘金币"
            "fertilizer", "farm" -> "肥料"
            "energy" -> "能量"
            else -> defaultUnit
        }
    }

    private fun JsonElement.asCleanString(): String? {
        val prim = this as? JsonPrimitive ?: return null
        return prim.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun JsonElement.asLongOrNull(): Long? {
        val prim = this as? JsonPrimitive ?: return null
        return prim.longOrNull ?: prim.contentOrNull?.trim()?.toLongOrNull()
    }
}
