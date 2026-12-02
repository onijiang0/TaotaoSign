package com.mangi.taotaosign.data

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Updates one account's persisted flag without serializing unrelated in-memory state. */
internal class PendingFlagStore {
    fun remove(file: File, flag: String, account: String, active: String, owner: String?, live: MutableSet<String>): Boolean {
        if (account.isBlank() || account != active || (live.isNotEmpty() && owner != account)) return false
        if (!flag.startsWith("coin::review_pending::")) return false
        var temporary: File? = null
        return try {
            if (!file.isFile) return false
            val mapper = ObjectMapper()
            val root = mapper.readTree(file) as? ObjectNode ?: return false
            val list = root.get("flagList") as? ArrayNode ?: return false
            if (list.any { !it.isTextual }) return false
            val values = list.map { it.asText() }
            if (flag in live && flag !in values) return false
            val remaining = values.filterNot { it == flag }
            val replacement = mapper.createArrayNode()
            remaining.forEach { replacement.add(it) }
            root.set<ArrayNode>("flagList", replacement)
            temporary = File.createTempFile(".status-", ".tmp", file.absoluteFile.parentFile)
            FileOutputStream(temporary).use { stream ->
                stream.write(mapper.writeValueAsBytes(root))
                stream.fd.sync()
            }
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            temporary = null
            live.remove(flag)
            true
        } catch (_: Exception) {
            false
        } finally {
            temporary?.delete()
        }
    }
}
