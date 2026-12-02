package com.mangi.taotaosign.task

import java.util.UUID

/** In-memory one-shot capabilities; neither account nor task ID leaves the host. */
class D11SnapshotBinding {
    private data class Entry(val account: String, val generation: Long, val title: String, val id: String, val issuedAt: Long, val fingerprint: String? = null)
    private val entries = mutableMapOf<String, Entry>()

    @Synchronized fun issue(account: String, generation: Long, title: String, id: String, now: Long): String {
        require(account.isNotBlank() && title.isNotBlank() && id.isNotBlank())
        entries.entries.removeAll { now - it.value.issuedAt > 300_000L || now < it.value.issuedAt }
        val token = UUID.randomUUID().toString()
        entries[token] = Entry(account, generation, title, id, now)
        return token
    }

    @Synchronized fun consume(token: String, account: String, generation: Long, title: String, now: Long): String? {
        val entry = entries.remove(token) ?: return null
        if (entry.fingerprint != null || account.isBlank() || entry.account != account || entry.generation != generation || entry.title != title ||
            now < entry.issuedAt || now - entry.issuedAt >= 300_000L) return null
        return entry.id
    }

    @Synchronized fun issueFlexible(account: String, generation: Long, title: String, id: String, fingerprint: String, now: Long): String {
        require(account.isNotBlank() && title.isNotBlank() && id.matches(Regex("[0-9]{1,24}")) && fingerprint.isNotBlank())
        entries.entries.removeAll { now - it.value.issuedAt > 300_000L || now < it.value.issuedAt }
        val token = UUID.randomUUID().toString()
        entries[token] = Entry(account, generation, title, id, now, fingerprint)
        return token
    }

    @Synchronized fun consumeFlexible(token: String, account: String, generation: Long, now: Long): D11BoundTask? {
        val entry = entries.remove(token) ?: return null
        val fingerprint = entry.fingerprint ?: return null
        if (account.isBlank() || entry.account != account || entry.generation != generation ||
            now < entry.issuedAt || now - entry.issuedAt >= 300_000L) return null
        return D11BoundTask(account, generation, entry.title, entry.id, fingerprint)
    }

    @Synchronized fun clear() = entries.clear()
}

internal object D11SnapshotStore {
    val bindings = D11SnapshotBinding()
}

data class D11BoundTask(val account: String, val generation: Long, val title: String, val id: String, val fingerprint: String? = null)
