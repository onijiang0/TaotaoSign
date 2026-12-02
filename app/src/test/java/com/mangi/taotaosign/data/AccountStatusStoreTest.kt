package com.mangi.taotaosign.data

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AccountStatusStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private fun newStore(root: File): Any {
        val type = try { Class.forName("com.mangi.taotaosign.data.AccountStatusStore") } catch (_: ClassNotFoundException) { null }
        assertNotNull("account-scoped status store missing", type)
        return type!!.getDeclaredConstructor(File::class.java, Status::class.java)
            .apply { isAccessible = true }.newInstance(root, Status())
    }
    private fun invoke(store: Any, operation: String, vararg args: Any): Any? {
        val method = store.javaClass.declaredMethods.first { it.name.startsWith(operation) && it.parameterCount == args.size }
        return method.apply { isAccessible = true }.invoke(store, *args)
    }

    @Test fun firstFlagSurvivesRestartAndPreservesExistingFlags() {
        val root = temp.newFolder()
        val store = newStore(root)
        invoke(store, "setFlag", "alice", "first")
        assertEquals(true, invoke(newStore(root), "hasFlag", "alice", "first"))
        invoke(newStore(root), "setFlag", "alice", "second")
        val restarted = newStore(root)
        assertEquals(true, invoke(restarted, "hasFlag", "alice", "first"))
        assertEquals(true, invoke(restarted, "hasFlag", "alice", "second"))
    }

    @Test fun switchingAccountsNeverLeaksOrOverwritesTheirFlags() {
        val root = temp.newFolder()
        val store = newStore(root)
        invoke(store, "setFlag", "alice", "alice-only")
        assertEquals(false, invoke(store, "hasFlag", "bob", "alice-only"))
        invoke(store, "setFlag", "bob", "bob-only")
        assertEquals(false, invoke(store, "hasFlag", "alice", "bob-only"))
        assertEquals(true, invoke(newStore(root), "hasFlag", "alice", "alice-only"))
        assertEquals(true, invoke(newStore(root), "hasFlag", "bob", "bob-only"))
    }

    @Test fun malformedStoredStatusIsNotOverwritten() {
        val root = temp.newFolder()
        val file = File(root, "alice/status.json")
        file.parentFile!!.mkdirs()
        file.writeText("{broken")
        try {
            invoke(newStore(root), "setFlag", "alice", "first")
            fail("corrupt status must stop writes")
        } catch (_: java.lang.reflect.InvocationTargetException) { }
        assertEquals("{broken", file.readText())
    }

    @Test fun interleavedInstancesPreserveBothFlags() {
        val root = temp.newFolder()
        val a = newStore(root)
        val b = newStore(root)
        assertEquals(false, invoke(a, "hasFlag", "alice", "first"))
        assertEquals(false, invoke(b, "hasFlag", "alice", "second"))
        invoke(a, "setFlag", "alice", "first")
        invoke(b, "setFlag", "alice", "second")
        val restarted = newStore(root)
        assertEquals(true, invoke(restarted, "hasFlag", "alice", "first"))
        assertEquals(true, invoke(restarted, "hasFlag", "alice", "second"))
    }

    @Test fun failedWriteRemainsBlockedInMemory() {
        val root = temp.newFolder()
        val store = newStore(root)
        invoke(store, "setFlag", "alice", "original")
        val accountDir = File(root, "alice")
        assertTrue(accountDir.renameTo(File(root, "saved-alice")))
        assertTrue(accountDir.createNewFile())
        try {
            invoke(store, "setFlag", "alice", "uncertain")
            fail("write should fail")
        } catch (_: java.lang.reflect.InvocationTargetException) { }
        assertEquals(true, invoke(store, "hasFlag", "alice", "uncertain"))
    }

    @Test fun failedWriteRemainsBlockedAfterStorageRecoversAndStoreRestarts() {
        val root = temp.newFolder()
        val store = newStore(root)
        invoke(store, "setFlag", "alice", "original")
        val accountDir = File(root, "alice")
        val saved = File(root, "saved-alice")
        assertTrue(accountDir.renameTo(saved))
        assertTrue(accountDir.createNewFile())
        try {
            invoke(store, "setFlag", "alice", "uncertain")
            fail("write should fail")
        } catch (_: java.lang.reflect.InvocationTargetException) { }
        assertTrue(accountDir.delete())
        assertTrue(saved.renameTo(accountDir))
        assertEquals(true, invoke(newStore(root), "hasFlag", "alice", "uncertain"))
        assertEquals(false, invoke(newStore(root), "hasFlag", "bob", "uncertain"))
    }

    @Test fun firstFlagAfterDayChangeIsRetained() {
        val root = temp.newFolder()
        val file = File(root, "alice/status.json")
        file.parentFile!!.mkdirs()
        file.writeText("""{"flagList":["yesterday"],"saveTime":1}""")
        invoke(newStore(root), "setFlag", "alice", "today")
        val restarted = newStore(root)
        assertEquals(false, invoke(restarted, "hasFlag", "alice", "yesterday"))
        assertEquals(true, invoke(restarted, "hasFlag", "alice", "today"))
    }

    @Test fun importedStatusIsPreservedByTheNextStoreUpdate() {
        val root = temp.newFolder()
        val first = newStore(root)
        invoke(first, "setFlag", "alice", "old")
        val imported = """{"flagList":["imported"],"saveTime":${System.currentTimeMillis()}}"""
        invoke(newStore(root), "importStatus", "alice", imported)
        invoke(first, "setFlag", "alice", "next")
        val restarted = newStore(root)
        assertEquals(true, invoke(restarted, "hasFlag", "alice", "imported"))
        assertEquals(true, invoke(restarted, "hasFlag", "alice", "next"))
        assertEquals(false, invoke(restarted, "hasFlag", "alice", "old"))
    }
}
