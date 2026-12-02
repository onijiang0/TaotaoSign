package com.mangi.taotaosign.util

import kotlinx.serialization.json.*

/** 从已有的脱敏响应日志中提取候选数值，不接触原始请求或发起网络调用。 */
internal object BalanceSample {
    private val apiName = Regex("mtop\\.[A-Za-z0-9_.]{1,150}")
    private val safeKey = Regex("[A-Za-z_]{1,48}")
    private val number = Regex("-?[0-9]{1,15}(?:\\.[0-9]{1,4})?")
    private val fields = setOf("totalcoin", "coinbalance", "coinnum", "fertilizernum", "fertilizerbalance", "fertilizer", "energy", "energynum", "energybalance", "totalenergy", "amount", "balance")
    private const val maxBody = 256_000
    private const val maxFields = 40
    private const val maxNodes = 6000

    fun extract(message: String, enabled: Boolean, full: Boolean): List<String> {
        if (!enabled || !full || !message.startsWith("[SPY-RESP] ") || message.length > maxBody) return emptyList()
        val rest = message.removePrefix("[SPY-RESP] ")
        val split = rest.indexOf(' ')
        if (split < 0) return emptyList()
        val api = rest.substring(0, split)
        if (!apiName.matches(api)) return emptyList()
        if (listOf("coingame", "farm", "orchard", "pentaprism").none { api.contains(it, ignoreCase = true) }) return emptyList()
        val json = try { Json.parseToJsonElement(rest.substring(split + 1)) } catch (_: Exception) { return emptyList() }
        val values = mutableListOf<String>()
        var visited = 0
        fun walk(node: JsonElement, path: String, depth: Int) {
            if (++visited > maxNodes || depth > 12 || values.size >= maxFields) return
            when (node) {
                is JsonObject -> for ((key, child) in node) {
                    if (!safeKey.matches(key) || values.size >= maxFields || visited >= maxNodes) continue
                    val next = if (path.isEmpty()) key else "$path.$key"
                    if (key.lowercase() in fields && child is JsonPrimitive && number.matches(child.content)) {
                        values.add("$next=${child.content}")
                    } else if (child is JsonObject || child is JsonArray) walk(child, next, depth + 1)
                }
                is JsonArray -> for (child in node.take(32)) walk(child, "$path[*]", depth + 1)
                else -> Unit
            }
        }
        walk(json, "", 0)
        return if (values.isEmpty()) emptyList() else listOf("[余额采样·候选] $api ${values.joinToString("; ")}")
    }
}
