package com.mangi.taotaosign.ui.viewmodel

import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.fasterxml.jackson.core.type.TypeReference
import com.mangi.taotaosign.BuildConfig
import com.mangi.taotaosign.model.CustomSettings
import com.mangi.taotaosign.util.DataStore
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.SettingsTransfer
import com.mangi.taotaosign.util.ToastUtil
import rikka.shizuku.Shizuku
import java.io.File

// 定义菜单项数据类
data class MenuItem(
    val title: String,
    val onClick: () -> Unit
)

// 定义各种弹窗类型
sealed class ExtendDialog {
    data object None : ExtendDialog()

    // 通用输入框 (用于获取DataStore / 调试字段)
    data class InputDialog(
        val title: String,
        val initialValue: String = "",
        val onConfirm: (String) -> Unit
    ) : ExtendDialog()
}

class ExtendViewModel : ViewModel() {

    // 列表项数据
    val menuItems = mutableStateListOf<MenuItem>()

    // 当前显示的弹窗状态
    var currentDialog by mutableStateOf<ExtendDialog>(ExtendDialog.None)
        private set

    // 初始化数据
    fun loadData(context: Context) {
        menuItems.clear()

        // 1. 每日单次运行设置
        menuItems.add(MenuItem("每日单次运行设置") {
            CustomSettings.showSingleRunMenu(context) { loadData(context) }
        })

        // 2. 配置备份与恢复
        menuItems.add(MenuItem("导出配置备份") {
            val file = SettingsTransfer.saveToDownloads()
            if (file != null) {
                ToastUtil.showToast(context, "已导出到下载目录：\n${file.name}")
            } else {
                ToastUtil.showToast(context, "导出失败，请检查存储权限")
            }
        })

        menuItems.add(MenuItem("从下载目录恢复配置") {
            val latest = latestExportFile()
            if (latest == null) {
                ToastUtil.showToast(context, "下载目录 TaotaoSign 下没有找到备份文件")
            } else {
                val backup = SettingsTransfer.backupCurrent()
                val result = SettingsTransfer.importJson(SettingsTransfer.readFile(latest))
                val tail = if (backup != null) "\n原配置已备份：${backup.name}" else ""
                ToastUtil.showToast(context, "${result.message}\n来源：${latest.name}$tail")
            }
        })

        // 3. 调试与权限检测
        if (BuildConfig.DEBUG) {
            menuItems.add(MenuItem("获取DataStore字段") {
                currentDialog = ExtendDialog.InputDialog("输入字段Key") { key ->
                    handleGetDataStore(context, key)
                }
            })

            menuItems.add(MenuItem("Shizuku权限状态检测") {
                ToastUtil.showToast(context, "Shizuku 就绪状态: ${isShizukuReady()}")
            })
        }
    }

    // --- 业务逻辑 ---

    fun dismissDialog() {
        currentDialog = ExtendDialog.None
    }

    private fun handleGetDataStore(context: Context, key: String) {
        val value: Any = try {
            DataStore.getOrCreate(key, object : TypeReference<Map<*, *>>() {})
        } catch (_: Exception) {
            DataStore.getOrCreate(key, object : TypeReference<String>() {})
        }
        ToastUtil.showToast(context, "$value \n输入内容: $key")
        dismissDialog()
    }

    /** 取下载目录下最新的配置导出文件 */
    private fun latestExportFile(): File? {
        return try {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "TaotaoSign"
            )
            if (!dir.isDirectory) return null
            dir.listFiles { f -> f.isFile && f.name.startsWith("taotaosign-settings") && f.name.endsWith(".json") }
                ?.maxByOrNull { it.lastModified() }
        } catch (e: Exception) {
            Log.printStackTrace("ExtendViewModel", "读取导出目录失败", e)
            null
        }
    }

    private fun isShizukuReady(): Boolean {
        return try {
            val isBinderAlive = Shizuku.pingBinder()
            val hasPermission = if (isBinderAlive) Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED else false
            isBinderAlive && hasPermission
        } catch (_: Exception) {
            false
        }
    }
}
