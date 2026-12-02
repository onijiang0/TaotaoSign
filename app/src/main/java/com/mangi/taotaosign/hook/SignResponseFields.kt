package com.mangi.taotaosign.hook

import kotlinx.serialization.json.*

/** Extract only bounded, non-identifying candidate state values from a JSON response. */
internal object SignResponseFields {
    private val candidate = Regex("(?i)(check.?in|signed|sign.?in|sign.?status|sign.?day|sign.?date)")
    private val forbidden = Regex("(?i)(token|secret|asac|cookie|session|signature|userid|user_id|uid|account|nick|phone|device|address|ticket|key|url)")
    private val safeKey = Regex("[A-Za-z][A-Za-z0-9_]{0,63}")
    private val safeValue = Regex("(?i)(true|false|signed|unsigned|checked|unchecked|success|failed|done|pending|complete|completed|available|unavailable|yes|no|[0-9]{1,3})")
    private val safeLeaf = Regex("(?i)(status|state|signed|sign.?in|sign.?day|sign.?date|check.?in|flag|count|days|day|today|completed|success|available)")

    fun extract(body: String): String {
        val root = try { Json.parseToJsonElement(body) } catch (_: Exception) { return "" }
        val result = mutableListOf<String>()
        fun visit(node: JsonElement, path: String, context: Boolean, depth: Int) {
            if (depth > 12 || result.size >= 80) return
            when (node) {
                is JsonObject -> node.forEach { (key, child) ->
                    if (!safeKey.matches(key) || forbidden.containsMatchIn(key)) return@forEach
                    val matched = candidate.containsMatchIn(key)
                    visit(child, if (path.isEmpty()) key else "$path.$key", context || matched, depth + 1)
                }
                is JsonArray -> node.take(20).forEachIndexed { i, child -> visit(child, "$path[$i]", context, depth + 1) }
                is JsonPrimitive -> if (context && safeLeaf.containsMatchIn(path.substringAfterLast('.')) && node !is JsonNull && safeValue.matches(node.content)) {
                    result.add("$path=${node.content}")
                }
            }
        }
        visit(root, "", false, 0)
        return result.joinToString(" ")
    }
}
