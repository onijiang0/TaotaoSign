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

    @Test
    fun hybridMigrationUpgradesDefaultZeroAndRespectsExplicitModes() {
        val upgradeDir = File(tempFolder.root, "upgrade").apply { mkdirs() }
        var mode = 0
        var persistCount = 0

        val migrated = FakeJumpConfigMigration.applyHybridDefaultIfNeeded(
            configDir = upgradeDir,
            currentModeCode = mode,
            setHybridDefault = { mode = 2 },
            persistConfig = {
                persistCount++
                true
            }
        )
        assertTrue(migrated)
        org.junit.Assert.assertEquals(2, mode)
        assertEqualsOne(persistCount)
        assertTrue(File(upgradeDir, FakeJumpConfigMigration.MARKER_HYBRID_V2).exists())

        // 标记存在后不再重复迁移，保留用户后续手动切换
        mode = 0
        val second = FakeJumpConfigMigration.applyHybridDefaultIfNeeded(
            configDir = upgradeDir,
            currentModeCode = mode,
            setHybridDefault = { mode = 2 },
            persistConfig = {
                persistCount++
                true
            }
        )
        assertFalse(second)
        org.junit.Assert.assertEquals(0, mode)
        assertEqualsOne(persistCount)

        // 用户已显式选择 1(仅伪装) 或 3(全部真实) 时保持不动并落盘 v2 标记
        val explicitDir = File(tempFolder.root, "explicit1").apply { mkdirs() }
        var explicitMode = 1
        var explicitPersist = 0
        val skipped1 = FakeJumpConfigMigration.applyHybridDefaultIfNeeded(
            configDir = explicitDir,
            currentModeCode = explicitMode,
            setHybridDefault = { explicitMode = 2 },
            persistConfig = {
                explicitPersist++
                true
            }
        )
        assertFalse(skipped1)
        org.junit.Assert.assertEquals(1, explicitMode)
        org.junit.Assert.assertEquals(0, explicitPersist)
        assertTrue(File(explicitDir, FakeJumpConfigMigration.MARKER_HYBRID_V2).exists())

        val explicitDir3 = File(tempFolder.root, "explicit3").apply { mkdirs() }
        var explicitMode3 = 3
        val skipped3 = FakeJumpConfigMigration.applyHybridDefaultIfNeeded(
            configDir = explicitDir3,
            currentModeCode = explicitMode3,
            setHybridDefault = { explicitMode3 = 2 },
            persistConfig = { true }
        )
        assertFalse(skipped3)
        org.junit.Assert.assertEquals(3, explicitMode3)
        assertTrue(File(explicitDir3, FakeJumpConfigMigration.MARKER_HYBRID_V2).exists())
    }

    @Test
    fun smartFakeV3MigrationUpgradesHybridTwoAndRespectsExplicitModes() {
        val upgradeDir = File(tempFolder.root, "upgrade_v3").apply { mkdirs() }
        var mode = 2
        var persistCount = 0

        val migrated = FakeJumpConfigMigration.applySmartFakeDefaultIfNeeded(
            configDir = upgradeDir,
            currentModeCode = mode,
            setSmartFakeDefault = { mode = 0 },
            persistConfig = {
                persistCount++
                true
            }
        )
        assertTrue(migrated)
        org.junit.Assert.assertEquals(0, mode)
        assertEqualsOne(persistCount)
        assertTrue(File(upgradeDir, FakeJumpConfigMigration.MARKER_SMART_FAKE_V3).exists())

        mode = 2
        val second = FakeJumpConfigMigration.applySmartFakeDefaultIfNeeded(
            configDir = upgradeDir,
            currentModeCode = mode,
            setSmartFakeDefault = { mode = 0 },
            persistConfig = {
                persistCount++
                true
            }
        )
        assertFalse(second)
        org.junit.Assert.assertEquals(2, mode)
        assertEqualsOne(persistCount)

        val explicitDir1 = File(tempFolder.root, "explicit_v3_1").apply { mkdirs() }
        var explicitMode1 = 1
        var explicitPersist1 = 0
        val skipped1 = FakeJumpConfigMigration.applySmartFakeDefaultIfNeeded(
            configDir = explicitDir1,
            currentModeCode = explicitMode1,
            setSmartFakeDefault = { explicitMode1 = 0 },
            persistConfig = {
                explicitPersist1++
                true
            }
        )
        assertFalse(skipped1)
        org.junit.Assert.assertEquals(1, explicitMode1)
        org.junit.Assert.assertEquals(0, explicitPersist1)
        assertTrue(File(explicitDir1, FakeJumpConfigMigration.MARKER_SMART_FAKE_V3).exists())

        val explicitDir3 = File(tempFolder.root, "explicit_v3_3").apply { mkdirs() }
        var explicitMode3 = 3
        val skipped3 = FakeJumpConfigMigration.applySmartFakeDefaultIfNeeded(
            configDir = explicitDir3,
            currentModeCode = explicitMode3,
            setSmartFakeDefault = { explicitMode3 = 0 },
            persistConfig = { true }
        )
        assertFalse(skipped3)
        org.junit.Assert.assertEquals(3, explicitMode3)
        assertTrue(File(explicitDir3, FakeJumpConfigMigration.MARKER_SMART_FAKE_V3).exists())
    }

    @Test
    fun antiRiskV4MigrationRunsOnceSetsSafeDefaultsAndRespectsLaterEdits() {
        val dir = File(tempFolder.root, "anti_risk_v4").apply { mkdirs() }
        var mode = 0
        var externalEnabled = true
        var cloudsailEnabled = true
        var quickReturnEnabled = true
        var persistCount = 0

        val migrated = FakeJumpConfigMigration.applyAntiRiskDefaultsIfNeeded(
            configDir = dir,
            currentModeCode = mode,
            applySafeDefaults = {
                if (mode == 0 || mode == 2) mode = 1
                externalEnabled = false
                cloudsailEnabled = false
                quickReturnEnabled = false
            },
            persistConfig = {
                persistCount++
                true
            }
        )
        assertTrue(migrated)
        org.junit.Assert.assertEquals(1, mode)
        assertFalse(externalEnabled)
        assertFalse(cloudsailEnabled)
        assertFalse(quickReturnEnabled)
        assertEqualsOne(persistCount)
        assertTrue(File(dir, FakeJumpConfigMigration.MARKER_ANTI_RISK_V4).exists())

        // 用户后续主动重新开启时，不再被二次迁移覆盖
        mode = 0
        externalEnabled = true
        val second = FakeJumpConfigMigration.applyAntiRiskDefaultsIfNeeded(
            configDir = dir,
            currentModeCode = mode,
            applySafeDefaults = {
                mode = 1
                externalEnabled = false
            },
            persistConfig = {
                persistCount++
                true
            }
        )
        assertFalse(second)
        org.junit.Assert.assertEquals(0, mode)
        assertTrue(externalEnabled)
        assertEqualsOne(persistCount)
    }

    private fun assertEqualsOne(actual: Int) {
        org.junit.Assert.assertEquals(1, actual)
    }
}
