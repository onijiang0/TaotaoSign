package com.mangi.taotaosign.task

import kotlinx.serialization.json.*
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale

/** Memory-only comparison of hashes. Parameter values and sensitive names are never logged. */
internal object D11SnapshotFieldDiff {
    private data class Parameter(val safeName: String?, val valueDigest: String)
    private data class Snapshot(val fields: Map<String, String>, val params: Map<String, Parameter>)
    private val snapshots = LinkedHashMap<String, Snapshot>()
    private val safeKeys = setOf("sceneid", "scenecode", "deliveryid", "implid", "activityid", "taskid", "tasktype",
        "bizcode", "subbizcode", "awardindex", "samplingrate", "originqueryid", "isreportexposure",
        "itemid", "skuid", "from", "source", "spm", "scm", "hd_from_id", "uniapp_id", "uniapp_page")
    private val keyShape = Regex("^[a-z][a-z0-9_.-]{0,31}$")
    private val sensitiveKey = Regex("asac|token|secret|auth|cookie|session|password|passwd|credential|private|signature|sign|key|sid|uid|utdid|imei|imsi|device|mobile|phone|email|userid|username|wua|ticket|security")
    private val longDigitSequence = Regex("[0-9]{6,}")

    private fun safeName(key: String): String? = key.takeIf {
        it in safeKeys || (keyShape.matches(it) && !sensitiveKey.containsMatchIn(it) && !longDigitSequence.containsMatchIn(it))
    }

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun snapshot(raw: String): Snapshot? {
      return try {
        if (raw.length > 131072) return null
        val item = Json.parseToJsonElement(raw) as? JsonObject ?: return null
        fun JsonObject.value(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val params = item["taskParams"] as? JsonObject ?: return null
        val assets = item["assets"] as? JsonObject ?: return null
        val action = assets.value("action")
        if (action.length > 8192) return null
        val fields = mapOf(
            "id" to params.value("deliveryId"),
            "type" to params.value("taskType").ifBlank { item.value("taskType") },
            "mode" to item.value("assetsMode"),
            "action_type" to assets.value("actionType"),
            "action_base" to action.substringBefore('?').substringBefore('#'),
            "fragment" to action.substringAfter('#', "").substringBefore('?')
        ).mapValues { digest(it.value) }
        val queries = listOf(action.substringBefore('#').substringAfter('?', ""),
            action.substringAfter('#', "").substringAfter('?', ""))
        val parsed = linkedMapOf<String, MutableList<String>>()
        for (part in queries.flatMap { it.split('&') }) {
            if (part.isEmpty()) continue
            val key = URLDecoder.decode(part.substringBefore('='), "UTF-8").lowercase(Locale.ROOT)
            val value = URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
            parsed.getOrPut(key) { mutableListOf() }.add(value)
        }
        val hashed = parsed.entries.associate { (key, values) ->
            digest(key) to Parameter(safeName(key), digest(values.sorted().joinToString("") { "${it.length}:$it" }))
        }
        Snapshot(fields, hashed)
      } catch (_: Exception) { null }
    }

    @Synchronized fun remember(fingerprint: String, raw: String) {
        val value = snapshot(raw) ?: return
        if (!snapshots.containsKey(fingerprint)) snapshots[fingerprint] = value
        while (snapshots.size > 128) snapshots.remove(snapshots.keys.first())
    }

    @Synchronized fun explain(fingerprint: String, raw: String): String {
        val old = snapshots[fingerprint] ?: return "unavailable:baseline"
        val current = snapshot(raw) ?: return "unavailable:current"
        val changes = old.fields.keys.filter { old.fields[it] != current.fields[it] }.toMutableList()
        val keys = (old.params.keys + current.params.keys).filter { old.params[it]?.valueDigest != current.params[it]?.valueDigest }
        val safe = keys.mapNotNull { old.params[it]?.safeName ?: current.params[it]?.safeName }.sorted()
        changes.addAll(safe.map { "query:$it" })
        val unknown = keys.size - safe.size
        if (unknown > 0) changes.add("query:unknown=$unknown")
        return changes.joinToString(",").ifBlank { "no_component_difference" }
    }
}
