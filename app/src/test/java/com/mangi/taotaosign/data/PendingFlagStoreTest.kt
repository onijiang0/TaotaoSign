package com.mangi.taotaosign.data

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PendingFlagStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private fun remove(file: File, account: String, active: String, owner: String?, flags: MutableSet<String>): Boolean {
        val type = try { Class.forName("com.mangi.taotaosign.data.PendingFlagStore") } catch (_: ClassNotFoundException) { null }
        assertNotNull("atomic account-bound flag store is missing", type)
        val instance = type!!.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        val method = type.declaredMethods.first { it.name.startsWith("remove") && it.parameterCount == 6 }
        method.isAccessible = true
        return method.invoke(instance, file, "coin::review_pending::task-A_42::1", account, active, owner, flags) as Boolean
    }

    @Test fun removesOnlySelectedFlagAndPreservesOtherFields() {
        val file = temp.newFile().apply { writeText("""{"flagList":["coin::review_pending::task-A_42::1","keep"],"saveTime":123,"other":"preserve"}""") }
        val flags = mutableSetOf("coin::review_pending::task-A_42::1", "keep")
        assertTrue(remove(file, "alice", "alice", "alice", flags))
        val result = com.fasterxml.jackson.databind.ObjectMapper().readTree(file)
        assertEquals(123, result["saveTime"].asInt())
        assertEquals("preserve", result["other"].asText())
        assertEquals(listOf("keep"), result["flagList"].map { it.asText() })
        assertEquals(setOf("keep"), flags)
    }

    @Test fun rejectsAccountMismatchWithoutChangingDiskOrMemory() {
        val original = """{"flagList":["coin::review_pending::task-A_42::1"],"saveTime":123}"""
        val file = temp.newFile().apply { writeText(original) }
        val flags = mutableSetOf("coin::review_pending::task-A_42::1")
        assertFalse(remove(file, "alice", "bob", "bob", flags))
        assertEquals(original, file.readText())
        assertEquals(1, flags.size)
        assertFalse(remove(file, "alice", "alice", null, flags))
        assertEquals(original, file.readText())
    }

    @Test fun malformedDiskStatusLeavesOriginalAndMemoryUntouched() {
        val file = temp.newFile().apply { writeText("{invalid") }
        val flags = mutableSetOf("coin::review_pending::task-A_42::1")
        assertFalse(remove(file, "alice", "alice", "alice", flags))
        assertEquals("{invalid", file.readText())
        assertEquals(1, flags.size)
    }
}
