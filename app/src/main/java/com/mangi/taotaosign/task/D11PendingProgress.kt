package com.mangi.taotaosign.task

import kotlinx.serialization.json.*

/** Read progress only; this does not establish settlement or clear its pending record. */
object D11PendingProgress {
    fun read(raw: String, deliveryId: String): String? {
        if (deliveryId.isBlank()) return null
        val root = try { Json.parseToJsonElement(raw) as? JsonObject } catch (_: Exception) { null } ?: return null
        val ret = root["ret"] as? JsonArray ?: return null
        if (ret.none { (it as? JsonPrimitive)?.contentOrNull?.startsWith("SUCCESS") == true }) return null
        val data = root["data"] as? JsonObject ?: return null
        val error = (data["errorCode"] as? JsonPrimitive)?.contentOrNull
        if (!error.isNullOrBlank() && error != "0" && !error.equals("success", true)) return null
        val model = data["model"] as? JsonArray ?: return null
        val matches = model.mapNotNull { it as? JsonObject }.filter {
            val params = it["taskParams"] as? JsonObject
            (params?.get("deliveryId") as? JsonPrimitive)?.contentOrNull == deliveryId
        }
        val progress = matches.singleOrNull()?.get("progress") as? JsonObject ?: return null
        val times = (progress["times"] as? JsonPrimitive)?.intOrNull ?: return null
        val max = (progress["maxTimes"] as? JsonPrimitive)?.intOrNull ?: return null
        if (times < 0 || max <= 0 || times > max) return null
        return "$times/$max"
    }
}
