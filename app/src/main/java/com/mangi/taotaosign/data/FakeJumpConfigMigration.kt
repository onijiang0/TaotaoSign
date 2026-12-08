package com.mangi.taotaosign.data

import java.io.File

/**
 * 一次性配置迁移：为升级前已生成旧 config_v2.json 的用户开启默认虚假跳转与外部跳转开关，
 * 迁移完成后写入标记文件，后续尊重用户的手动关闭或真实跳转切换，不再强行覆盖。
 */
object FakeJumpConfigMigration {
    const val MARKER_NAME = ".fake_jump_defaults_v1"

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
}
