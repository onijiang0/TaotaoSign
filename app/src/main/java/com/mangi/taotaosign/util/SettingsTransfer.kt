package com.mangi.taotaosign.util

import android.os.Environment
import com.mangi.taotaosign.BuildConfig
import com.mangi.taotaosign.data.Config
import com.mangi.taotaosign.model.Model
import com.mangi.taotaosign.util.maps.UserMap
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 配置备份与恢复。
 *
 * 设计目标：
 * 1. 只做「任务开关 + 调度参数」这类用户可感知配置的搬运，不碰运行态数据（Status / 账号缓存）。
 * 2. 导入必须是字段级容错的——一个字段写坏不影响其余字段，未知字段只统计不报错。
 * 3. 导入前自动留一份当前配置快照，出问题能原样退回去。
 *
 * 存储格式为一个自描述 JSON：
 * {
 *   "magic": "taotaosign-settings",
 *   "schema": 1,
 *   "appVersion": "0.9.9",
 *   "createdAt": 1690000000000,
 *   "fieldCount": 42,
 *   "models": { "BaseModel": { "checkInterval": "50" } }
 * }
 */
object SettingsTransfer {
    private const val TAG = "SettingsTransfer"

    private const val MAGIC = "taotaosign-settings"
    private const val SCHEMA = 1
    private const val BACKUP_DIR_NAME = "backup"
    private const val FILE_PREFIX = "taotaosign-settings"

    /** 导入结果，applied = 实际改动字段数，skipped = 值未变化，unknown = 本版本不认识的字段 */
    data class ApplyResult(
        val applied: Int,
        val skipped: Int,
        val unknown: Int,
        val message: String
    ) {
        val changed: Boolean get() = applied > 0
    }

    // ---------------------------------------------------------------- 导出

    /**
     * 把当前所有模块的字段值序列化成 JSON 文本。
     * 直接复用 ModelField.getConfigValue()，保证与落盘格式完全一致，不引入第二套序列化规则。
     */
    fun exportJson(): String {
        val root = JSONObject()
        val models = JSONObject()
        var fieldCount = 0

        Model.getModelConfigMap().forEach { (modelCode, modelConfig) ->
            val fields = JSONObject()
            modelConfig.getAllFields().values.forEach { field ->
                val raw = runCatching { field.getConfigValue() }.getOrNull()
                // "null" 表示该字段当前没有值（默认值本身为 null），导出没有意义且会让导入端误存成字符串
                if (!raw.isNullOrBlank() && raw != "null") {
                    fields.put(field.code, raw)
                    fieldCount++
                }
            }
            if (fields.length() > 0) {
                models.put(modelCode, fields)
            }
        }

        root.put("magic", MAGIC)
        root.put("schema", SCHEMA)
        root.put("appVersion", BuildConfig.VERSION_NAME)
        root.put("createdAt", System.currentTimeMillis())
        root.put("fieldCount", fieldCount)
        root.put("models", models)
        return root.toString(2)
    }

    /**
     * 导出到公共下载目录，返回落盘文件；失败返回 null。
     */
    fun saveToDownloads(): File? {
        return try {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "TaotaoSign"
            )
            if (!dir.exists() && !dir.mkdirs()) {
                Log.error(TAG, "创建导出目录失败: ${dir.absolutePath}")
                return null
            }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date())
            val file = File(dir, "$FILE_PREFIX-$stamp.json")
            file.writeText(exportJson(), Charsets.UTF_8)
            Log.record(TAG, "配置已导出: ${file.absolutePath}")
            file
        } catch (e: Exception) {
            Log.printStackTrace(TAG, "导出配置失败", e)
            null
        }
    }

    // ---------------------------------------------------------------- 导入

    /**
     * 导入配置。
     *
     * @param json 待导入的 JSON 文本
     * @param dryRun 为 true 时只统计不写回，用于导入前预览
     */
    fun importJson(json: String, dryRun: Boolean = false): ApplyResult {
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            return ApplyResult(0, 0, 0, "配置内容不是合法 JSON")
        }

        if (root.optString("magic") != MAGIC) {
            return ApplyResult(0, 0, 0, "不是桃桃签的配置文件")
        }
        val schema = root.optInt("schema", 0)
        if (schema <= 0 || schema > SCHEMA) {
            return ApplyResult(0, 0, 0, "配置版本不兼容（文件 $schema，当前 $SCHEMA）")
        }
        val models = root.optJSONObject("models")
            ?: return ApplyResult(0, 0, 0, "配置缺少 models 段")

        val modelConfigMap = Model.getModelConfigMap()
        var applied = 0
        var skipped = 0
        var unknown = 0
        val failedFields = ArrayList<String>()

        models.keys().forEach modelLoop@{ modelCode ->
            val config = modelConfigMap[modelCode]
            val srcFields = models.optJSONObject(modelCode)
            if (config == null || srcFields == null) {
                unknown += srcFields?.length() ?: 1
                return@modelLoop
            }
            srcFields.keys().forEach fieldLoop@{ fieldCode ->
                val field = config.getModelField(fieldCode) ?: run {
                    unknown++
                    return@fieldLoop
                }
                val incoming = srcFields.optString(fieldCode, "")
                if (incoming.isEmpty() || incoming == "null") {
                    skipped++
                    return@fieldLoop
                }
                val current = runCatching { field.getConfigValue() }.getOrNull()
                if (current == incoming) {
                    skipped++
                    return@fieldLoop
                }
                if (dryRun) {
                    applied++
                    return@fieldLoop
                }
                val ok = runCatching { field.setConfigValue(incoming) }.isSuccess
                if (ok) {
                    applied++
                } else {
                    skipped++
                    failedFields.add("$modelCode.${field.code}")
                }
            }
        }

        if (!dryRun && applied > 0) {
            val userId = UserMap.currentUid
            val saved = try {
                Config.save(userId, true)
            } catch (e: Exception) {
                Log.printStackTrace(TAG, "导入后保存配置失败", e)
                false
            }
            if (saved != true) {
                return ApplyResult(applied, skipped, unknown, "字段已写入但保存失败，重启后可能失效")
            }
        }

        val prefix = if (dryRun) "可导入" else "已导入"
        val msg = buildString {
            append(prefix)
            append(" ")
            append(applied)
            append(" 项")
            if (skipped > 0) append("，跳过 $skipped 项")
            if (unknown > 0) append("，忽略未知 $unknown 项")
            if (failedFields.isNotEmpty()) append("，写入失败 ${failedFields.size} 项")
        }
        Log.record(TAG, msg)
        return ApplyResult(applied, skipped, unknown, msg)
    }

    /**
     * 导入前把当前配置另存一份，便于回滚。返回备份文件路径，失败返回 null。
     */
    fun backupCurrent(): File? {
        return try {
            val dir = File(Files.MAIN_DIR, BACKUP_DIR_NAME)
            if (!dir.exists() && !dir.mkdirs()) {
                Log.error(TAG, "创建备份目录失败: ${dir.absolutePath}")
                return null
            }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date())
            val file = File(dir, "$FILE_PREFIX-before-import-$stamp.json")
            file.writeText(exportJson(), Charsets.UTF_8)
            Log.record(TAG, "导入前已备份: ${file.absolutePath}")
            file
        } catch (e: Exception) {
            Log.printStackTrace(TAG, "备份当前配置失败", e)
            null
        }
    }

    /** 列出已有备份，最新在前。 */
    fun listBackups(): List<File> {
        val dir = File(Files.MAIN_DIR, BACKUP_DIR_NAME)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    /** 读取指定文件的文本内容。 */
    fun readFile(file: File): String = file.readText(Charsets.UTF_8)
}
