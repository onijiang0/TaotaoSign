package com.mangi.taotaosign.data

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Calendar

/** Account-scoped daily flags. A failed read or atomic write fails closed. */
internal class AccountStatusStore(private val root: File, private val state: Status) {
    private val mapper = ObjectMapper()
    private var owner: String? = null
    private var document: ObjectNode? = null
    private val failedAccounts = mutableSetOf<String>()

    private fun <T> transaction(account: String, writing: Boolean = false, operation: () -> T): T = synchronized(PROCESS_LOCK) {
        fileFor(account) // Reject invalid account paths before touching storage.
        if (!root.isDirectory && !root.mkdirs()) error("cannot create status root")
        val digest = MessageDigest.getInstance("SHA-256").digest(account.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        RandomAccessFile(File(root, ".status-$digest.lock"), "rw").use { lockFile ->
            lockFile.channel.lock().use {
                check(lockFile.length() == 0L) { "status write requires verification" }
                if (writing) {
                    lockFile.writeByte(1)
                    lockFile.fd.sync()
                }
                val result = operation()
                if (writing) {
                    lockFile.setLength(0)
                    lockFile.fd.sync()
                }
                result
            }
        }
    }

    private fun fileFor(account: String): File {
        require(account.isNotBlank() && account != "." && account != ".." &&
            !account.contains('/') && !account.contains('\\') && !account.contains('\u0000'))
        val dir = File(root, account)
        require(dir.canonicalFile.parentFile == root.canonicalFile)
        return File(dir, "status.json")
    }

    private fun ensureLoaded(account: String) {
        val file = fileFor(account)
        if (owner != account) {
            // Parse into a separate object before replacing any live state.
            val loaded = if (file.exists()) {
                require(file.isFile && file.length() > 0) { "status file is empty or unavailable" }
                mapper.readTree(file) as? ObjectNode ?: error("invalid status")
            } else mapper.createObjectNode().apply {
                set<com.fasterxml.jackson.databind.node.ArrayNode>("flagList", mapper.createArrayNode())
                put("saveTime", System.currentTimeMillis())
            }
            val flags = loaded.get("flagList") ?: error("missing flags")
            require(flags.isArray && flags.all { it.isTextual }) { "invalid flags" }
            val time = loaded.get("saveTime") ?: error("missing timestamp")
            require(time.isIntegralNumber && time.asLong() >= 0) { "invalid timestamp" }
            state.flagList.clear()
            flags.forEach { state.flagList.add(it.asText()) }
            state.saveTime = time.asLong()
            document = loaded
            owner = account
        }
        val saved = Calendar.getInstance().apply { timeInMillis = state.saveTime }
        val today = Calendar.getInstance()
        if (state.saveTime == 0L || saved.get(Calendar.YEAR) < today.get(Calendar.YEAR) ||
            (saved.get(Calendar.YEAR) == today.get(Calendar.YEAR) && saved.get(Calendar.DAY_OF_YEAR) < today.get(Calendar.DAY_OF_YEAR))) {
            state.flagList.clear()
            state.saveTime = today.timeInMillis
        }
    }

    fun hasFlag(account: String, flag: String): Boolean = readFlag(account, flag) ?: true

    @Synchronized fun readFlag(account: String, flag: String): Boolean? = try { transaction(account) {
        if (account in failedAccounts) return@transaction null
        owner = null
        ensureLoaded(account)
        flag in state.flagList
    } } catch (_: Exception) { null }

    @Synchronized fun setFlag(account: String, flag: String) {
        try {
            transaction(account, writing = true) {
                check(account !in failedAccounts) { "status write failed earlier" }
                owner = null
                ensureLoaded(account)
                if (state.flagList.add(flag)) saveLoaded(account)
            }
        } catch (e: Exception) {
            failedAccounts.add(account)
            throw e
        }
    }

    @Synchronized fun removeFlag(account: String, flag: String) = transaction(account, writing = true) {
        check(account !in failedAccounts) { "status write failed earlier" }
        owner = null
        ensureLoaded(account)
        if (state.flagList.remove(flag)) {
            try { saveLoaded(account) } catch (e: Exception) { state.flagList.add(flag); failedAccounts.add(account); throw e }
        }
    }

    @Synchronized fun clearPrefix(account: String, prefix: String) = transaction(account, writing = true) {
        check(account !in failedAccounts) { "status write failed earlier" }
        owner = null
        ensureLoaded(account)
        val removed = state.flagList.filter { it.startsWith(prefix) }
        if (removed.isNotEmpty()) {
            state.flagList.removeAll(removed.toSet())
            try { saveLoaded(account) } catch (e: Exception) { state.flagList.addAll(removed); failedAccounts.add(account); throw e }
        }
    }

    @Synchronized fun save(account: String) = transaction(account, writing = true) {
        check(account !in failedAccounts) { "status write failed earlier" }
        owner = null
        ensureLoaded(account)
        try { saveLoaded(account) } catch (e: Exception) { failedAccounts.add(account); throw e }
    }

    private fun saveLoaded(account: String) {
        val updated = document!!.deepCopy()
        val flags = mapper.createArrayNode()
        state.flagList.sorted().forEach { flags.add(it) }
        updated.set<com.fasterxml.jackson.databind.node.ArrayNode>("flagList", flags)
        val now = System.currentTimeMillis()
        updated.put("saveTime", now)
        writeDocument(fileFor(account), updated)
        state.saveTime = now
        document = updated
    }

    private fun writeDocument(file: File, updated: ObjectNode) {
        val parent = file.parentFile ?: error("missing parent")
        if (!parent.isDirectory && !parent.mkdirs()) error("cannot create status directory")
        var temporary: File? = null
        try {
            temporary = File.createTempFile(".status-", ".tmp", parent)
            FileOutputStream(temporary).use { it.write(mapper.writeValueAsBytes(updated)); it.fd.sync() }
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            temporary = null
        } finally { temporary?.delete() }
    }

    @Synchronized fun importStatus(account: String, json: String) = transaction(account, writing = true) {
        val imported = mapper.readTree(json) as? ObjectNode ?: error("invalid status")
        val flags = imported.get("flagList") ?: error("missing flags")
        val time = imported.get("saveTime") ?: error("missing timestamp")
        require(flags.isArray && flags.all { it.isTextual } && time.isIntegralNumber && time.asLong() >= 0)
        writeDocument(fileFor(account), imported)
        owner = null
        document = null
    }

    @Synchronized fun removeVerified(account: String, flag: String): Boolean = transaction(account, writing = true) {
        if (account in failedAccounts) return@transaction false
        owner = null
        ensureLoaded(account)
        val file = fileFor(account)
        val ok = PendingFlagStore().remove(file, flag, account, account, owner, state.flagList)
        if (ok) { owner = null; document = null }
        ok
    }

    @Synchronized fun unload() {
        state.flagList.clear()
        state.saveTime = 0L
        owner = null
        document = null
    }

    companion object { private val PROCESS_LOCK = Any() }
}
