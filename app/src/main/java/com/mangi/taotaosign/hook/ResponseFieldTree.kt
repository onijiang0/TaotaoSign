package com.mangi.taotaosign.hook

import kotlinx.serialization.json.*

/** Diagnostic schema only: no values, with dynamic keys hidden and limits explicit. */
internal object ResponseFieldTree {
    private val keyPattern = Regex("[A-Za-z_][A-Za-z0-9_]{0,47}")
    private val identifierDigits = Regex("[0-9]{4,}")
    private val sensitiveKey = Regex("(?i)(token|secret|password|cookie|session|asac|signature|userid|user_id|uid|account|phone|device|email|address|ticket|api_?key)")
    private val dynamicParent = Regex("(?i)(map|dict|dictionary|lookup|users|accounts|members)$")

    fun describe(body: String): String {
        val root = try { Json.parseToJsonElement(body) } catch (_: Exception) { return "解析失败" }
        if (root !is JsonObject && root !is JsonArray) return "解析失败：非对象或数组"
        val lines = mutableListOf<String>()
        var truncated = false
        fun visit(element: JsonElement, path: String, depth: Int) {
            if (depth > 32 || lines.size >= 2500) { truncated = true; return }
            val kind = when (element) {
                is JsonObject -> "object"
                is JsonArray -> "array"
                is JsonNull -> "null"
                is JsonPrimitive -> when { element.isString -> "string"; element.booleanOrNull != null -> "boolean"; else -> "number" }
            }
            lines.add("${path.ifEmpty { "<root>" }} : $kind")
            when (element) {
                is JsonObject -> element.forEach { (key, child) ->
                    val safe = if (!dynamicParent.containsMatchIn(path.substringAfterLast('.')) && keyPattern.matches(key) && !identifierDigits.containsMatchIn(key) && !sensitiveKey.containsMatchIn(key) && key.length <= 32) key else "<hidden-key>"
                    visit(child, if (path.isEmpty()) safe else "$path.$safe", depth + 1)
                }
                is JsonArray -> element.forEachIndexed { index, child -> visit(child, "$path[$index]", depth + 1) }
                is JsonPrimitive -> if (element.isString) {
                    val value = element.content.trimStart()
                    if (value.startsWith('{') || value.startsWith('[')) {
                        val embedded = try { Json.parseToJsonElement(value) } catch (_: Exception) { null }
                        if (embedded is JsonObject || embedded is JsonArray) visit(embedded, "$path.<json>", depth + 1)
                    }
                }
            }
        }
        visit(root, "", 0)
        if (truncated) lines.add("[字段树已截断：节点或深度超过限制]")
        return lines.joinToString("\n")
    }
}
