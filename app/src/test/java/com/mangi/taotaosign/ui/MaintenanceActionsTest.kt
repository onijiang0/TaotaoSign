package com.mangi.taotaosign.ui

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MaintenanceActionsTest {
    @get:Rule val temp = TemporaryFolder()
    private fun instance(name: String): Any = try {
        Class.forName("com.mangi.taotaosign.ui.$name").getField("INSTANCE").get(null)
    } catch (e: ClassNotFoundException) { throw AssertionError("Missing $name", e) }
    private fun clear(directory: File): Pair<Int, List<*>> {
        val obj = instance("LogCleanup")
        val result = obj.javaClass.getMethod("clear", File::class.java).invoke(obj, directory)
        return (result.javaClass.getMethod("getDeleted").invoke(result) as Int) to
            (result.javaClass.getMethod("getFailures").invoke(result) as List<*>)
    }

    @Test fun manualRunSendsEvenWhenConfigDirectoryWasRemoved() {
        val directory = temp.newFolder("removed-config")
        assertTrue(directory.delete())
        var sent = 0
        val entry = instance("ManualRunEntry")
        val callback: () -> Unit = { sent++ }
        entry.javaClass.getMethod("send", Function0::class.java).invoke(entry, callback)
        assertEquals(1, sent)
        assertFalse(directory.exists())
    }

    @Test fun clearLogsDeletesOnlyRegularFilesAndKeepsBackups() {
        val directory = temp.newFolder("logs")
        val file = File(directory, "record.log").apply { writeText("content") }
        val backup = File(directory, "bak").apply { mkdir() }
        File(backup, "old.log").writeText("old")
        val result = clear(directory)
        assertEquals(1, result.first)
        assertTrue(result.second.isEmpty())
        assertFalse(file.exists())
        assertTrue(File(backup, "old.log").exists())
    }

    @Test fun failedDeleteAndUnreadableDirectoryAreReported() {
        val directory = temp.newFolder("failure")
        val file = File(directory, "locked.log").apply { writeText("content") }
        val failure = object : File(file.path) { override fun delete() = false }
        val stub = object : File(directory.path) { override fun listFiles(): Array<File> = arrayOf(failure) }
        val result = clear(stub)
        assertEquals(listOf("locked.log"), result.second)
        assertTrue(file.exists())
        val notDirectory = temp.newFile("not-directory")
        assertFalse(clear(notDirectory).second.isEmpty())
    }
}
