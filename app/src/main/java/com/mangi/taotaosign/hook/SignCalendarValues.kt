package com.mangi.taotaosign.hook

import kotlinx.serialization.json.*

/** Only a fixed calendar path and whitelisted scalar values may reach diagnostics. */
internal object SignCalendarValues {
    @JvmName("describe")
    fun describe(body: String): String {
        val root = try { Json.parseToJsonElement(body) } catch (_: Exception) { return "" }
        var node: JsonElement = root
        for (key in listOf("data", "model", "dailyHomePage", "userSign", "signCard", "shortCalendar", "calendar")) {
            node = (node as? JsonObject)?.get(key) ?: return ""
        }
        val calendar = node as? JsonArray ?: return ""
        fun safe(value: JsonElement?): String {
            val scalar = value as? JsonPrimitive ?: return "unknown"
            return when (scalar.content) { "true", "false", "1", "0" -> scalar.content; else -> "unknown" }
        }
        val lines = calendar.take(30).mapIndexed { index, item ->
            val entry = item as? JsonObject
            "index=$index isToday=${safe(entry?.get("isToday"))} signed=${safe(entry?.get("signed"))}"
        }.toMutableList()
        if (calendar.size > 30) lines.add("calendar=truncated")
        return lines.joinToString("\n")
    }
}
