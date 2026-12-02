package com.mangi.taotaosign.task

/** Classify a binding without exposing identifiers or selecting a replacement task. */
object D11SnapshotDiagnosis {
    /** Diagnostic only: return syntactically safe key names, never parameter values. */
    fun changedQueryKeys(first: String, second: String): String {
        if (first.isBlank() || second.isBlank()) return "UNAVAILABLE"
        if (first.length > 131072 || second.length > 131072) return "LIMIT_EXCEEDED"
        val keyShape = Regex("^[A-Za-z_][A-Za-z0-9_.-]{0,47}$")
        val longDigits = Regex("[0-9]{6,}")
        fun query(s: String): String = listOf(s.substringBefore('#').substringAfter('?', ""),
            s.substringAfter('#', "").substringAfter('?', "")).filter { it.isNotEmpty() }.joinToString("&")
        fun parse(s: String): Map<String, List<String>> {
            val result = linkedMapOf<String, MutableList<String>>()
            if (s.isEmpty()) return result
            val parts = s.split('&')
            require(parts.size <= 1024)
            for (part in parts) {
                val key = java.net.URLDecoder.decode(part.substringBefore('='), "UTF-8")
                val value = java.net.URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
                result.getOrPut(key) { mutableListOf() }.add(value)
            }
            return result
        }
        return try {
            val raw1 = query(first)
            val raw2 = query(second)
            val a = parse(raw1)
            val b = parse(raw2)
            val changed = (a.keys + b.keys).filter { a[it] != b[it] }
            if (changed.isEmpty()) {
                if (raw1 == raw2) "SAME" else "ORDER_OR_ENCODING_CHANGED"
            } else {
                val names = changed.filter { keyShape.matches(it) && !longDigits.containsMatchIn(it) }.sorted().toMutableList()
                val unsafe = changed.size - names.size
                if (unsafe > 0) names.add("UNSAFE_KEY=$unsafe")
                val eurlKey = changed.singleOrNull { it.equals("eurl", ignoreCase = true) }
                val extra = if (eurlKey == null) "" else {
                    val left = a[eurlKey]?.singleOrNull()
                    val right = b[eurlKey]?.singleOrNull()
                    try {
                        val l = java.net.URI(left ?: "")
                        val r = java.net.URI(right ?: "")
                        if (l.host == null || r.host == null || l.scheme !in setOf("http", "https") || r.scheme !in setOf("http", "https")) {
                            ";eurl_base=OPAQUE;eurl_query=OPAQUE"
                        } else {
                            val lBase = listOf(l.scheme.lowercase(), l.host.lowercase(), l.port.toString(), l.rawUserInfo.orEmpty(), l.rawPath.orEmpty())
                            val rBase = listOf(r.scheme.lowercase(), r.host.lowercase(), r.port.toString(), r.rawUserInfo.orEmpty(), r.rawPath.orEmpty())
                            val nestedLeft = parse(listOf(l.rawQuery.orEmpty(), l.rawFragment.orEmpty().substringAfter('?', "")).filter { it.isNotEmpty() }.joinToString("&"))
                            val nestedRight = parse(listOf(r.rawQuery.orEmpty(), r.rawFragment.orEmpty().substringAfter('?', "")).filter { it.isNotEmpty() }.joinToString("&"))
                            val nestedChanged = (nestedLeft.keys + nestedRight.keys).filter { nestedLeft[it] != nestedRight[it] }
                            val nestedSafe = nestedChanged.filter { keyShape.matches(it) && !longDigits.containsMatchIn(it) }.sorted().toMutableList()
                            val nestedUnsafe = nestedChanged.size - nestedSafe.size
                            if (nestedUnsafe > 0) nestedSafe.add("UNSAFE_KEY=$nestedUnsafe")
                            val nestedNames = if (nestedChanged.isEmpty()) "" else ";eurl_keys=${nestedSafe.joinToString(",")}"
                            ";eurl_base=${if (lBase == rBase) "SAME" else "CHANGED"}" +
                                ";eurl_query=${if (l.rawQuery == r.rawQuery && l.rawFragment == r.rawFragment) "SAME" else "CHANGED"}" + nestedNames
                        }
                    } catch (_: Exception) { ";eurl_base=OPAQUE;eurl_query=OPAQUE" }
                }
                names.joinToString(",") + extra
            }
        } catch (_: Exception) {
            "PARSE_ERROR"
        }
    }

    fun compareDetails(type1: String, mode1: String, actionType1: String, action1: String,
                       type2: String, mode2: String, actionType2: String, action2: String): List<String> {
        fun compare(a: String, b: String) = when {
            a.isBlank() || b.isBlank() -> "MISSING"
            a == b -> "SAME"
            else -> "CHANGED"
        }
        fun components(action: String): List<String> {
            val beforeFragment = action.substringBefore('#')
            return listOf(beforeFragment.substringBefore('?'),
                if ('?' in beforeFragment) beforeFragment.substringAfter('?') else "",
                if ('#' in action) action.substringAfter('#') else "")
        }
        val a = components(action1)
        val b = components(action2)
        return listOf(compare(type1, type2), compare(mode1, mode2), compare(actionType1, actionType2),
            compare(a[0], b[0]), compare(a[1], b[1]), compare(a[2], b[2]))
    }

    fun classify(titles: List<String>, ids: List<String>, title: String, id: String): String {
        if (title.isBlank() || id.isBlank() || titles.size != ids.size) return "INVALID"
        val matches = ids.indices.filter { ids[it] == id }
        return when {
            matches.isEmpty() -> "ID_MISSING"
            matches.size > 1 -> "ID_DUPLICATE"
            titles[matches.single()] != title -> "TITLE_CHANGED"
            else -> "MATCH"
        }
    }
}
