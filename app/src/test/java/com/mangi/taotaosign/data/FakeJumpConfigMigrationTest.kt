package com.mangi.taotaosign.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FakeJumpConfigMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun migratesOnceAndRespectsLaterUserChanges() {
        val configDir = tempFolder.root
        var fakeJumpEnabled = false
        var persistCount = 0

        val first = FakeJumpConfigMigration.applyOnceIfNeeded(
            configDir = configDir,
            enableDefaults = { fakeJumpEnabled = true },
            persistConfig = {
                persistCount++
                true
            }
        )
        assertTrue(first)
        assertTrue(fakeJumpEnabled)
        assertEqualsOne(persistCount)
        assertTrue(File(configDir, FakeJumpConfigMigration.MARKER_NAME).exists())

        // 模拟用户之后手动关闭
        fakeJumpEnabled = false
        val second = FakeJumpConfigMigration.applyOnceIfNeeded(
            configDir = configDir,
            enableDefaults = { fakeJumpEnabled = true },
            persistConfig = {
                persistCount++
                true
            }
        )
        assertFalse(second)
        assertFalse(fakeJumpEnabled)
        assertEqualsOne(persistCount)
    }

    @Test
    fun failedPersistDoesNotWriteMarkerSoNextLoadRetries() {
        val configDir = tempFolder.root
        val first = FakeJumpConfigMigration.applyOnceIfNeeded(
            configDir = configDir,
            enableDefaults = {},
            persistConfig = { false }
        )
        assertFalse(first)
        assertFalse(File(configDir, FakeJumpConfigMigration.MARKER_NAME).exists())

        val second = FakeJumpConfigMigration.applyOnceIfNeeded(
            configDir = configDir,
            enableDefaults = {},
            persistConfig = { true }
        )
        assertTrue(second)
        assertTrue(File(configDir, FakeJumpConfigMigration.MARKER_NAME).exists())
    }

    private fun assertEqualsOne(actual: Int) {
        org.junit.Assert.assertEquals(1, actual)
    }
}
