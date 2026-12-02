package com.mangi.taotaosign.ui

import androidx.compose.runtime.mutableStateMapOf

/** UI-owned in-flight operations; a late reply must never finish a newer request. */
internal class CommandRequests {
    private val requests = mutableStateMapOf<String, String>()
    private fun group(operation: String) = if (operation == "list" || operation == "release") "pending" else operation
    fun begin(operation: String, id: String): Boolean {
        val key = group(operation)
        if (requests.containsKey(key)) return false
        requests[key] = id
        return true
    }
    fun isBusy(operation: String) = requests.containsKey(group(operation))
    fun matches(operation: String, id: String) = requests[group(operation)] == id
    fun finish(operation: String, id: String): Boolean {
        if (!matches(operation, id)) return false
        requests.remove(group(operation))
        return true
    }
    fun clear() = requests.clear()
}
