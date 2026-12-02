package com.mangi.taotaosign.task

import kotlinx.serialization.json.*

/** A gateway acknowledgement alone does not confirm a business action or a credit. */
internal object BusinessReceipt {
    fun isConfirmed(response: String): Boolean {
        val root = try { Json.parseToJsonElement(response) as? JsonObject } catch (_: Exception) { null } ?: return false
        val retValue = root["ret"]
        if (retValue != null) {
            val ret = retValue as? JsonArray ?: return false
            if (ret.isEmpty() || ret.any {
                    val code = (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.contentOrNull
                    code == null || !(code.equals("SUCCESS", true) || code.startsWith("SUCCESS::", true))
                }) return false
        }
        val data = root["data"] as? JsonObject ?: return false
        val code = (data["errorCode"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val success = (data["isSuccess"] as? JsonPrimitive)?.booleanOrNull
        if (code.isNotEmpty() && !code.equals("success", true)) return false
        if (success == false) return false
        return code.equals("success", true) || success == true
    }
}
