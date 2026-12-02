package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettlementEvidenceStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun evidenceSurvivesRestartAndIsScopedToTheAccount() {
        val dir = temp.newFolder()
        val store = SettlementEvidenceStore(dir)
        assertTrue(store.record("alice", "coin", "2141", "123456", true, true, 1234L))
        val rows = SettlementEvidenceStore(dir).list("alice")
        assertEquals(1, rows.size)
        assertEquals("123456", rows.single().taskId)
        assertTrue(rows.single().requestConfirmed)
        assertTrue(rows.single().progressConfirmed)
        assertEquals("待确认", rows.single().credit)
        assertTrue(rows.single().display().contains("任务 ID 123456"))
        assertTrue(rows.single().display().contains("奖励到账：待确认"))
        assertTrue(SettlementEvidenceStore(dir).list("bob").isEmpty())
        assertTrue(SettlementEvidenceStore(dir).list("").isEmpty())
        assertFalse(dir.listFiles()!!.any { it.readText().contains("alice") })
    }

    @Test fun requestSuccessAloneNeverConfirmsProgressOrCredit() {
        val dir = temp.newFolder()
        assertTrue(SettlementEvidenceStore(dir).record("alice", "coin", "2141", "456", true, false, 100L))
        val row = SettlementEvidenceStore(dir).list("alice").single()
        assertTrue(row.requestConfirmed)
        assertFalse(row.progressConfirmed)
        assertEquals("待确认", row.credit)
        assertFalse(SettlementEvidenceStore(dir).record("alice", "coin", "2141", "", true, false, 100L))
    }

    @Test fun inaccessibleEvidenceStorageDoesNotPretendTheListIsEmpty() {
        val file = temp.newFile()
        try {
            SettlementEvidenceStore(file).list("alice")
            fail("storage error must be distinguishable from an empty history")
        } catch (_: java.io.IOException) { }
    }

    @Test fun activeRunEvidenceCannotBeWrittenAfterAccountSwitch() {
        val base = temp.newFolder()
        val users = com.mangi.taotaosign.util.maps.UserMap
        val original = users.currentUid
        users.setCurrentUserId("alice")
        assertTrue(TaskRunState.tryStart("evidence-account-test"))
        try {
            assertTrue(SettlementEvidenceStore.recordForActiveRun(base, "alice", "coin", "2141", "42", true, false, 100L) { "alice" })
            users.setCurrentUserId("bob")
            assertFalse(SettlementEvidenceStore.recordForActiveRun(base, "alice", "coin", "2141", "42", true, true, 101L) { "alice" })
        } finally {
            TaskRunState.finishRun("evidence-account-test", true, "done")
            users.setCurrentUserId(original)
        }
    }

    @Test fun activeRunEvidenceRequiresMatchingLiveSession() {
        val base = temp.newFolder()
        val users = com.mangi.taotaosign.util.maps.UserMap
        val original = users.currentUid
        users.setCurrentUserId("alice")
        assertTrue(TaskRunState.tryStart("live-evidence-test"))
        try {
            assertFalse(SettlementEvidenceStore.recordForActiveRun(base, "alice", "coin", "2141", "42", true, false, 100L) { "bob" })
            assertFalse(SettlementEvidenceStore.recordForActiveRun(base, "alice", "coin", "2141", "42", true, false, 100L) { null })
            var calls = 0
            assertFalse(SettlementEvidenceStore.recordForActiveRun(base, "alice", "coin", "2141", "42", true, false, 100L) { if (++calls == 1) "alice" else "bob" })
            assertTrue(SettlementEvidenceStore.recordForActiveRun(base, "alice", "coin", "2141", "42", true, false, 100L) { "alice" })
            assertEquals(1, SettlementEvidenceStore(java.io.File(base, "settlement-evidence")).list("alice").size)
        } finally {
            TaskRunState.finishRun("live-evidence-test", true, "done")
            users.setCurrentUserId(original)
        }
    }
}
