package com.mangi.taotaosign.task

import kotlinx.serialization.json.*

/** Return only the matching refreshed parameters; malformed or ambiguous responses fail closed. */
object D11RefreshGuard {
    fun selectParams(response: String, deliveryId: String): String? {
        if (deliveryId.isBlank()) return null
        val root = try { Json.parseToJsonElement(response) as? JsonObject } catch (_: Exception) { null } ?: return null
        val ret = root["ret"] as? JsonArray ?: return null
        if (ret.none { (it as? JsonPrimitive)?.contentOrNull?.startsWith("SUCCESS") == true }) return null
        val data = root["data"] as? JsonObject ?: return null
        val error = (data["errorCode"] as? JsonPrimitive)?.contentOrNull
        if (!error.isNullOrBlank() && error != "0" && !error.equals("success", true)) return null
        val model = data["model"] as? JsonArray ?: return null
        val matches = model.mapNotNull { (it as? JsonObject)?.get("taskParams") as? JsonObject }
            .filter { (it["deliveryId"] as? JsonPrimitive)?.contentOrNull == deliveryId }
        val params = matches.singleOrNull() ?: return null
        if ((params["implId"] as? JsonPrimitive)?.contentOrNull.isNullOrBlank() ||
            (params["fromToken"] as? JsonPrimitive)?.contentOrNull.isNullOrBlank()) return null
        return params.toString()
    }
}
