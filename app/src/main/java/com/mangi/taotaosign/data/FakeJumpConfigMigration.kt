package com.mangi.taotaosign.data

import com.mangi.taotaosign.util.JumpExecutionMode
import java.io.File

/**
 * 一次性配置迁移：为升级前已生成旧 config_v2.json 的用户开启默认虚假跳转与外部跳转开关，
 * 迁移完成后写入标记文件，后续尊重用户的手动关闭或真实跳转切换，不再强行覆盖。
 */
object FakeJumpConfigMigration {
    const val MARKER_NAME = ".fake_jump_defaults_v1"
    const val MARKER_HYBRID_V2 = ".jump_mode_hybrid_v2"
    const val MARKER_SMART_FAKE_V3 = ".jump_mode_smart_fake_v3"
    const val MARKER_ANTI_RISK_V4 = ".anti_risk_hardening_v4"

    @JvmStatic
    fun applyOnceIfNeeded(
        configDir: File,
        enableDefaults: () -> Unit,
        persistConfig: () -> Boolean
    ): Boolean {
        val marker = File(configDir, MARKER_NAME)
        if (marker.exists()) return false
        enableDefaults()
        val persisted = try {
            persistConfig()
        } catch (_: Throwable) {
            false
        }
        if (persisted) {
            try {
                if (!configDir.exists()) configDir.mkdirs()
                marker.writeText("migratedAt=${System.currentTimeMillis()}\n", Charsets.UTF_8)
            } catch (_: Throwable) {
                return false
            }
        }
        return persisted
    }

    @JvmStatic
    fun applyHybridDefaultIfNeeded(
        configDir: File,
        currentModeCode: Int?,
        setHybridDefault: () -> Unit,
        persistConfig: () -> Boolean
    ): Boolean {
        val marker = File(configDir, MARKER_HYBRID_V2)
        if (marker.exists()) return false

        val needsUpgrade = currentModeCode == null || currentModeCode == JumpExecutionMode.SMART_FAKE.code
        if (!needsUpgrade) {
            try {
                if (!configDir.exists()) configDir.mkdirs()
                marker.writeText("skippedAt=${System.currentTimeMillis()} mode=$currentModeCode\n", Charsets.UTF_8)
            } catch (_: Throwable) {
            }
            return false
        }

        setHybridDefault()
        val persisted = try {
            persistConfig()
        } catch (_: Throwable) {
            false
        }
        if (persisted) {
            try {
                if (!configDir.exists()) configDir.mkdirs()
                marker.writeText("migratedAt=${System.currentTimeMillis()}\n", Charsets.UTF_8)
            } catch (_: Throwable) {
                return false
            }
        }
        return persisted
    }

    @JvmStatic
    fun applySmartFakeDefaultIfNeeded(
        configDir: File,
        currentModeCode: Int?,
        setSmartFakeDefault: () -> Unit,
        persistConfig: () -> Boolean
    ): Boolean {
        val marker = File(configDir, MARKER_SMART_FAKE_V3)
        if (marker.exists()) return false

        val needsUpgrade = currentModeCode == null || currentModeCode == JumpExecutionMode.HYBRID_CALLBACK_REAL.code
        if (!needsUpgrade) {
            try {
                if (!configDir.exists()) configDir.mkdirs()
                marker.writeText("skippedAt=${System.currentTimeMillis()} mode=$currentModeCode\n", Charsets.UTF_8)
            } catch (_: Throwable) {
            }
            return false
        }

        setSmartFakeDefault()
        val persisted = try {
            persistConfig()
        } catch (_: Throwable) {
            false
        }
        if (persisted) {
            try {
                if (!configDir.exists()) configDir.mkdirs()
                marker.writeText("migratedAt=${System.currentTimeMillis()}\n", Charsets.UTF_8)
            } catch (_: Throwable) {
                return false
            }
        }
        return persisted
    }

    @JvmStatic
    fun applyAntiRiskDefaultsIfNeeded(
        configDir: File,
        currentModeCode: Int?,
        applySafeDefaults: () -> Unit,
        persistConfig: () -> Boolean
    ): Boolean {
        val marker = File(configDir, MARKER_ANTI_RISK_V4)
        if (marker.exists()) return false

        applySafeDefaults()
        val persisted = try {
            persistConfig()
        } catch (_: Throwable) {
            false
        }
        if (persisted) {
            try {
                if (!configDir.exists()) configDir.mkdirs()
                marker.writeText(
                    "migratedAt=${System.currentTimeMillis()} prevMode=$currentModeCode\n",
                    Charsets.UTF_8
                )
            } catch (_: Throwable) {
                return false
            }
        }
        return persisted
    }
}
