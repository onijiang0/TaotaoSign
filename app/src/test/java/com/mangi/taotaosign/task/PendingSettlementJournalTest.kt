package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PendingSettlementJournalTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun accountSwitchAfterSubmissionKeepsOriginalMarkerAcrossRestart() {
        val users = com.mangi.taotaosign.util.maps.UserMap
        val dir = temp.newFolder()
        val journal = PendingSettlementJournal(dir)
        users.setCurrentUserId("alice")
        assertTrue(TaskRunState.tryStart("journal-switch-test"))
        try {
            assertEquals("ok", journal.submitOnce("alice", "coin-sign", "daily", "sign") {
                users.setCurrentUserId("bob")
                users.setCurrentUserId("alice")
                "ok"
            })
            val method = journal.javaClass.declaredMethods.firstOrNull { it.name.startsWith("resolveForActiveRun") }
            assertNotNull("account-bound resolution is missing", method)
            method!!.isAccessible = true
            assertEquals(false, method.invoke(journal, "alice", "coin-sign", "daily", "sign"))
            var sentAgain = false
            assertNull(PendingSettlementJournal(dir).submitOnce("alice", "coin-sign", "daily", "sign") {
                sentAgain = true; "ok"
            })
            assertFalse(sentAgain)
        } finally {
            TaskRunState.finishRun("journal-switch-test", false, "done")
            users.setCurrentUserId(null)
        }
    }

    @Test fun failedStatusWriteAfterSubmissionStillBlocksAfterRestart() {
        val journalDir = temp.newFolder()
        val invalidStatusRoot = temp.newFile()
        val journal = PendingSettlementJournal(journalDir)
        var calls = 0
        assertEquals("ok", journal.submitOnce("alice", "coin-sign", "daily", "sign") { calls++; "ok" })
        val store = com.mangi.taotaosign.data.AccountStatusStore(invalidStatusRoot, com.mangi.taotaosign.data.Status())
        try {
            store.setFlag("alice", "signed")
            fail("status write must fail")
        } catch (_: Exception) { }
        assertNull(PendingSettlementJournal(journalDir).submitOnce("alice", "coin-sign", "daily", "sign") { calls++; "again" })
        assertEquals(1, calls)
    }

    @Test fun failedJournalWriteNeverSubmitsBeforeOrAfterRestart() {
        val invalidDir = temp.newFile()
        var calls = 0
        repeat(2) {
            assertNull(PendingSettlementJournal(invalidDir).submitOnce("alice", "coin-sign", "daily", "sign") { calls++; "ok" })
        }
        assertEquals(0, calls)
    }

    @Test fun unchangedRunningAccountCanClearConfirmedMarker() {
        val users = com.mangi.taotaosign.util.maps.UserMap
        users.setCurrentUserId("alice")
        assertTrue(TaskRunState.tryStart("journal-confirm-test"))
        try {
            val journal = PendingSettlementJournal(temp.newFolder())
            assertTrue(journal.tryBegin("alice", "coin-sign", "daily", "sign"))
            assertTrue(journal.resolveForActiveRun("alice", "coin-sign", "daily", "sign"))
            assertFalse(journal.isPending("alice", "coin-sign", "daily", "sign"))
        } finally {
            TaskRunState.finishRun("journal-confirm-test", true, "done")
            users.setCurrentUserId(null)
        }
    }

    @Test fun nonNumericTaskIdsRemainProtectedAndAssociatedAcrossRestart() {
        val dir = temp.newFolder()
        val journal = PendingSettlementJournal(dir)
        assertTrue(journal.tryBeginCoin("account-one", "2141", "77", "task-A_42", 1))
        val id = journal.pendingIds().single()
        assertFalse(PendingSettlementJournal(dir).tryBeginCoin("account-one", "2141", "77", "task-A_42", 1))
        assertTrue(PendingSettlementJournal(dir).belongsToAccount(id, "account-one"))
        assertFalse(PendingSettlementJournal(dir).belongsToAccount(id, "account-two"))
        assertEquals("coin::review_pending::task-A_42::1", journal.relatedCoinFlag(id, "account-one"))
    }

    @Test fun relatedCoinFlagCanOnlyBeRecoveredForItsOriginalAccount() {
        val journal = PendingSettlementJournal(temp.newFolder())
        val begin = journal.javaClass.declaredMethods.firstOrNull { it.name.startsWith("tryBeginCoin") }
        val flag = journal.javaClass.declaredMethods.firstOrNull { it.name.startsWith("relatedCoinFlag") }
        assertNotNull("missing coin association", begin)
        assertNotNull("missing account-bound flag lookup", flag)
        begin!!.isAccessible = true
        flag!!.isAccessible = true
        assertEquals(true, begin.invoke(journal, "account-one", "2141", "77", "42", 2))
        val id = journal.pendingIds().single()
        assertNull(flag.invoke(journal, id, "account-two"))
        assertEquals("coin::review_pending::42::2", flag.invoke(journal, id, "account-one"))
    }

    @Test fun newRecordShowsSafeMetadataWithoutAccountOrCredentials() {
        val dir = temp.newFolder()
        val journal = PendingSettlementJournal(dir)
        assertTrue(journal.tryBegin("private-account-123", "farm-sign", "8773", "83603"))
        val file = dir.listFiles()!!.single()
        val content = file.readText()
        assertTrue("category should identify activity", content.contains("farm-sign"))
        assertTrue("scene should identify activity", content.contains("8773"))
        assertTrue("task should identify activity", content.contains("83603"))
        assertFalse(content.contains("private-account-123"))
        assertFalse(content.contains("fromToken"))
    }

    @Test fun ambiguousSubmissionBlocksAfterRestartUntilConfirmed() {
        val directory = temp.newFolder()
        val journal = PendingSettlementJournal(directory)
        val begin = journal.javaClass.declaredMethods.firstOrNull { it.name.startsWith("submitOnce") }
        assertNotNull("operation guard is missing", begin)
        begin!!.isAccessible = true
        var calls = 0
        val submit: () -> String = { calls++; "" }
        assertEquals("", begin.invoke(journal, "account", "coin-sign", "daily", "sign", submit))
        assertNull(begin.invoke(PendingSettlementJournal(directory), "account", "coin-sign", "daily", "sign", submit))
        assertEquals(1, calls)
        assertTrue(journal.resolve("account", "coin-sign", "daily", "sign"))
        assertEquals("", begin.invoke(journal, "account", "coin-sign", "daily", "sign", submit))
        assertEquals(2, calls)
    }

    @Test fun manualReleaseRejectsInvalidIdsAndOnlyReleasesSelectedMarker() {
        val directory = temp.newFolder()
        val journal = PendingSettlementJournal(directory)
        assertTrue(journal.tryBegin("account", "coin", "scene", "first"))
        assertTrue(journal.tryBegin("account", "coin", "scene", "second"))
        val listMethod = journal.javaClass.declaredMethods.firstOrNull { it.name.startsWith("pendingIds") }
        assertNotNull("pending entry listing is not implemented", listMethod)
        val releaseMethod = journal.javaClass.declaredMethods.firstOrNull { it.name.startsWith("releaseById") }
        assertNotNull("manual pending release is not implemented", releaseMethod)
        listMethod!!.isAccessible = true
        releaseMethod!!.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val entries = listMethod.invoke(journal) as List<String>
        assertEquals(2, entries.size)
        assertEquals(false, releaseMethod.invoke(journal, "../outside.pending"))
        assertEquals(true, releaseMethod.invoke(journal, entries.first()))
        assertEquals(1, (listMethod.invoke(PendingSettlementJournal(directory)) as List<*>).size)
    }

    @Test fun pendingSurvivesNewJournalAndSeparatesAccounts() {
        val type = try { Class.forName("com.mangi.taotaosign.task.PendingSettlementJournal") } catch (_: ClassNotFoundException) { null }
        assertNotNull("missing durable pending journal", type)
        val constructor = type!!.getDeclaredConstructor(File::class.java)
        constructor.isAccessible = true
        val begin = type.declaredMethods.first { it.name.startsWith("tryBegin") && it.parameterCount == 4 }.apply { isAccessible = true }
        val resolve = type.declaredMethods.first { it.name.startsWith("resolve") }.apply { isAccessible = true }
        val folder = temp.newFolder()
        val first = constructor.newInstance(folder)
        assertEquals(true, begin.invoke(first, "account-a", "d11", "scene-1", "task-1"))
        val restarted = constructor.newInstance(folder)
        assertEquals(false, begin.invoke(restarted, "account-a", "d11", "scene-1", "task-1"))
        assertEquals(true, begin.invoke(restarted, "account-b", "d11", "scene-1", "task-1"))
        assertEquals(true, resolve.invoke(restarted, "account-a", "d11", "scene-1", "task-1"))
        assertEquals(true, begin.invoke(first, "account-a", "d11", "scene-1", "task-1"))
        assertEquals(false, begin.invoke(first, "account-b", "d11", "scene-1", "task-1"))
    }

    @Test fun storageFailureAndMissingAccountFailClosed() {
        val type = try { Class.forName("com.mangi.taotaosign.task.PendingSettlementJournal") } catch (_: ClassNotFoundException) { null }
        assertNotNull("missing durable pending journal", type)
        val constructor = type!!.getDeclaredConstructor(File::class.java).apply { isAccessible = true }
        val begin = type.declaredMethods.first { it.name.startsWith("tryBegin") && it.parameterCount == 4 }.apply { isAccessible = true }
        assertEquals(false, begin.invoke(constructor.newInstance(temp.newFile()), "a", "d11", "s", "t"))
        assertEquals(false, begin.invoke(constructor.newInstance(temp.newFolder()), "", "d11", "s", "t"))
    }
}
