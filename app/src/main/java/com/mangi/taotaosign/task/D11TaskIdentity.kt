package com.mangi.taotaosign.task

import com.mangi.taotaosign.util.InteractiveTaskFilter
import kotlinx.serialization.json.*
import java.security.MessageDigest

/** A conservative identity for browse-only selections. Values are never logged. */
internal object D11TaskIdentity {
    // Unknown query parameters may affect the destination, so retain all of them.
    fun fingerprint(raw: String): String? = fingerprint(raw, false)

    /** A previously verified snapshot may have a new display title, but must retain its full target. */
    fun fingerprintVerified(raw: String): String? = fingerprint(raw, true)

    fun fingerprintJump(raw: String): String? = fingerprint(raw, allowRenamedJump = false, allowAnyJump = true)

    private fun fingerprint(raw: String, allowRenamedJump: Boolean, allowAnyJump: Boolean = false): String? {
        val item = try { Json.parseToJsonElement(raw) as? JsonObject } catch (_: Exception) { null } ?: return null
        fun JsonObject.value(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val params = item["taskParams"] as? JsonObject ?: return null
        val id = params.value("deliveryId").takeIf { it.matches(Regex("[0-9]{1,24}")) } ?: return null
        val type = params.value("taskType").ifBlank { item.value("taskType") }
        val assets = item["assets"] as? JsonObject ?: return null
        val title = assets.value("title")
        val action = assets.value("action")
        val actionType = assets.value("actionType")
        val mode = item.value("assetsMode")
        val verifiedJump = type == "task_jump" && (allowRenamedJump || title in setOf("好物沉浸看", "好物随心逛")) &&
            actionType == "ACTION_ND" && mode == "REMOTE" && action.startsWith("https://")
        if (!allowAnyJump && type !in setOf("task_browse", "system_task_browse") && !verifiedJump) return null
        if (title.isBlank() || action.isBlank() || action.length > 8192 ||
            InteractiveTaskFilter.isInteractiveTask(type, actionType, action, title, assets.value("desc"), mode)) return null
        val base = action.substringBefore('?').substringBefore('#')
        if (base.isBlank()) return null
        val fragment = action.substringAfter('#', "").substringBefore('?')
        val target = try {
            val queryParts = listOf(action.substringBefore('#').substringAfter('?', ""), action.substringAfter('#', "").substringAfter('?', ""))
            queryParts.flatMap { it.split('&') }.mapNotNull { part ->
                if (part.isEmpty()) return@mapNotNull null
                val key = java.net.URLDecoder.decode(part.substringBefore('='), "UTF-8").lowercase(java.util.Locale.ROOT)
                key + "=" + java.net.URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
            }.sorted()
        } catch (_: Exception) { return null }
        val material = listOf(id, type, mode, actionType, base, fragment).plus(target).joinToString("") { "${it.length}:$it" }
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        D11SnapshotFieldDiff.remember(fingerprint, raw)
        return fingerprint
    }
}
