package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PendingManagementTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun listIdentifiesOwnershipWithoutRemovingPendingMarkers() {
        val dir = temp.newFolder()
        val journal = PendingSettlementJournal(dir)
        assertTrue(journal.tryBegin("account-one", "coin", "2141", "123"))
        val manager = PendingManagement(dir)
        assertTrue(manager.listForAccount("account-one").single().endsWith("|owned"))
        assertTrue(manager.listForAccount("account-two").single().endsWith("|unknown"))
        assertTrue(manager.listForAccount("").single().endsWith("|unknown"))
        assertFalse(manager.listForAccount("account-two").single().contains("|coin|2141|123|"))
        assertEquals(1, journal.pendingIds().size)
    }

    @Test fun boundReleaseRefusesAnAccountThatChangedBeforeRemoval() {
        val dir = temp.newFolder()
        val journal = PendingSettlementJournal(dir)
        assertTrue(journal.tryBegin("account-one", "farm-sign", "8773", "83603"))
        val id = journal.pendingIds().single()
        val users = com.mangi.taotaosign.util.maps.UserMap
        val original = users.currentUid
        try {
            users.setCurrentUserId("account-two")
            assertFalse(PendingManagement(dir).releaseForBoundAccount(id, "account-one") { true })
            assertEquals(listOf(id), journal.pendingIds())
            users.setCurrentUserId("account-one")
            assertTrue(PendingManagement(dir).releaseForBoundAccount(id, "account-one") { true })
        } finally { users.setCurrentUserId(original) }
    }

    @Test fun accountChangeWaitsUntilBoundReleaseFinishes() {
        val dir = temp.newFolder()
        val journal = PendingSettlementJournal(dir)
        assertTrue(journal.tryBeginCoin("account-one", "2141", "77", "42", 0))
        val id = journal.pendingIds().single()
        val users = com.mangi.taotaosign.util.maps.UserMap
        val original = users.currentUid
        val entered = java.util.concurrent.CountDownLatch(1)
        val resume = java.util.concurrent.CountDownLatch(1)
        val switched = java.util.concurrent.CountDownLatch(1)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        try {
            users.setCurrentUserId("account-one")
            val release = pool.submit<Boolean> {
                PendingManagement(dir).releaseForBoundAccount(id, "account-one") {
                    entered.countDown()
                    resume.await(5, java.util.concurrent.TimeUnit.SECONDS)
                }
            }
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            val switch = pool.submit { users.setCurrentUserId("account-two"); switched.countDown() }
            assertFalse(switched.await(100, java.util.concurrent.TimeUnit.MILLISECONDS))
            resume.countDown()
            assertTrue(release.get(5, java.util.concurrent.TimeUnit.SECONDS))
            switch.get(5, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals("account-two", users.currentUid)
        } finally {
            resume.countDown()
            pool.shutdownNow()
            users.setCurrentUserId(original)
        }
    }

    @Test fun allRecordTypesRequireMatchingAccountBeforeRelease() {
        val dir = temp.newFolder()
        val journal = PendingSettlementJournal(dir)
        assertTrue(journal.tryBegin("account-one", "farm-sign", "8773", "83603"))
        val id = journal.pendingIds().single()
        val manager = PendingManagement(dir)
        assertFalse(manager.releaseForAccount(id, "account-two") { true })
        assertEquals(listOf(id), journal.pendingIds())
        assertTrue(manager.releaseForAccount(id, "account-one") { true })
    }

    @Test fun anonymousLegacyRecordsCannotBeReleasedWithoutOwnershipProof() {
        val dir = temp.newFolder()
        val journal = PendingSettlementJournal(dir)
        assertTrue(journal.tryBegin("account-one", "farm", "5387", "42"))
        val id = journal.pendingIds().single()
        File(dir, id).writeText("")
        assertFalse(PendingManagement(dir).releaseForAccount(id, "account-one") { true })
        assertEquals(listOf(id), journal.pendingIds())
    }

    @Test fun releaseClearsOnlyTheAssociatedCurrentAccountFlag() {
        val dir = temp.newFolder()
        val journal = PendingSettlementJournal(dir)
        val begin = journal.javaClass.declaredMethods.firstOrNull { it.name.startsWith("tryBeginCoin") }
        val method = PendingManagement::class.java.declaredMethods.firstOrNull { it.name.startsWith("releaseForAccount") && it.parameterCount == 3 }
        assertNotNull(begin)
        assertNotNull("account-aware release is missing", method)
        begin!!.isAccessible = true
        method!!.isAccessible = true
        assertEquals(true, begin.invoke(journal, "account-one", "2141", "77", "42", 2))
        val id = journal.pendingIds().single()
        val flags = mutableSetOf("coin::review_pending::42::2", "coin::review_pending::99::1")
        val clear: (String) -> Boolean = { flags.remove(it); true }
        val manager = PendingManagement(dir)
        assertEquals(false, method.invoke(manager, id, "account-two", clear))
        assertEquals(2, flags.size)
        assertEquals(true, method.invoke(manager, id, "account-one", clear))
        assertEquals(setOf("coin::review_pending::99::1"), flags)
        assertTrue(journal.pendingIds().isEmpty())
    }

    @Test fun runningTaskCannotReleasePendingRecord() {
        val dir = temp.newFolder()
        val journal = PendingSettlementJournal(dir)
        assertTrue(journal.tryBegin("a", "farm-sign", "8773", "x"))
        val id = journal.pendingIds().single()
        val type = try { Class.forName("com.mangi.taotaosign.task.PendingManagement") } catch (_: ClassNotFoundException) { null }
        assertNotNull("missing pending management", type)
        val manager = type!!.getDeclaredConstructor(File::class.java).apply { isAccessible = true }.newInstance(dir)
        val release = type.declaredMethods.first { it.name.startsWith("release") }.apply { isAccessible = true }
        assertTrue(TaskRunState.tryStart("test-running"))
        try {
            assertEquals(false, release.invoke(manager, id))
            assertEquals(listOf(id), journal.pendingIds())
        } finally { TaskRunState.finishRun("test-running", true, "finished") }
        assertEquals(true, release.invoke(manager, id))
        assertTrue(journal.pendingIds().isEmpty())
    }
}
