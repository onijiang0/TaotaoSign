package com.mangi.taotaosign.task

import java.io.File

/** Must only be exposed through an authenticated host command. */
internal class PendingManagement(directory: File) {
    private val journal = PendingSettlementJournal(directory)
    fun list(): List<String> = journal.pendingDescriptions()
    fun listForAccount(account: String): List<String> = list().map { entry ->
        val id = entry.substringBefore('|')
        if (account.isNotBlank() && journal.belongsToAccount(id, account)) "$entry|owned"
        else "$id|历史记录|未知|未知|0|unknown"
    }
    fun release(id: String): Boolean = TaskRunState.runIfIdle { journal.releaseById(id) }
    fun releaseForBoundAccount(id: String, account: String, clearFlag: (String) -> Boolean): Boolean =
        synchronized(com.mangi.taotaosign.data.Status.Companion) {
            synchronized(com.mangi.taotaosign.util.maps.UserMap) {
                val users = com.mangi.taotaosign.util.maps.UserMap
                account.isNotBlank() && users.currentUid == account && releaseForAccount(id, account, clearFlag)
            }
        }
    fun releaseForAccount(id: String, account: String, clearFlag: (String) -> Boolean): Boolean = TaskRunState.runIfIdle {
        if (!journal.belongsToAccount(id, account)) return@runIfIdle false
        if (journal.hasCoinAssociation(id)) {
            val flag = journal.relatedCoinFlag(id, account) ?: return@runIfIdle false
            if (!clearFlag(flag)) return@runIfIdle false
        }
        journal.releaseById(id)
    }
}
