package com.mangi.taotaosign.ui

import org.json.JSONObject
import com.mangi.taotaosign.model.BaseModel
import com.mangi.taotaosign.entity.UserEntity
import com.mangi.taotaosign.util.DataStore
import com.mangi.taotaosign.data.Config

import android.content.Intent
import android.content.BroadcastReceiver
import android.content.pm.PackageManager
import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mangi.taotaosign.TaotaoSignApplication.Companion.PREFERENCES_KEY
import com.mangi.taotaosign.TaotaoSignApplication.Companion.hasPermissions
import com.mangi.taotaosign.ui.extension.openUrl
import com.mangi.taotaosign.ui.extension.performNavigationToSettings
import com.mangi.taotaosign.ui.screen.MainScreen
import com.mangi.taotaosign.ui.theme.AppTheme
import com.mangi.taotaosign.ui.theme.ThemeManager
import com.mangi.taotaosign.ui.viewmodel.MainViewModel
import com.mangi.taotaosign.util.CommandUtil
import com.mangi.taotaosign.util.Files
import com.mangi.taotaosign.util.IconManager
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.PermissionUtil
import com.mangi.taotaosign.util.ToastUtil
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    // Shizuku 监听器
    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == 1234) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                ToastUtil.showToast(this, "Shizuku 授权成功！")

                // 关键修改：
                lifecycleScope.launch {
                    CommandUtil.executeCommand(this@MainActivity, "echo init_shizuku")
                    delay(200)
                }
            } else {
                ToastUtil.showToast(this, "Shizuku 授权被拒绝")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)


        // 2. 检查权限并初始化逻辑
        hasPermissions = PermissionUtil.checkOrRequestFilePermissions(this)
        if (hasPermissions) {
            viewModel.initAppLogic()
        }

        // 3. 初始化 Shizuku
        setupShizuku()

        // 4. 同步图标状态
        val prefs = getSharedPreferences(PREFERENCES_KEY, MODE_PRIVATE)
        IconManager.syncIconState(this, prefs.getBoolean("is_icon_hidden", false))


        // 5. 设置 Compose 内容
        setContent {
            // 收集 ViewModel 状态
            val oneWord by viewModel.oneWord.collectAsStateWithLifecycle()
            val activeUser by viewModel.activeUser.collectAsStateWithLifecycle()
            val moduleStatus by viewModel.moduleStatus.collectAsStateWithLifecycle()
            //  获取实时的 UserEntity 列表
            val userList by viewModel.userList.collectAsStateWithLifecycle()
            // 使用 derivedStateOf 优化性能，只在 userList 变化时重新映射
            val uidList by remember {
                derivedStateOf { userList.map { it.userId } }
            }
            val isDynamicColor by ThemeManager.isDynamicColor.collectAsStateWithLifecycle()

            // AppTheme 会处理状态栏颜色
            AppTheme(dynamicColor = isDynamicColor) {
                MainScreen(
                    oneWord = oneWord,
                    activeUserName = activeUser?.showName?.ifBlank { "默认配置" } ?: userList.firstOrNull()?.showName ?: "桃桃签",
                    moduleStatus = moduleStatus,
                    viewModel = viewModel,
                    isDynamicColor = isDynamicColor, // 传给 MainScreen
                    // 传入回调
                    userList = userList, // 传入列表
                    // 🔥 处理跳转逻辑
                    onNavigateToSettings = { selectedUser ->
                        performNavigationToSettings(selectedUser)
                    },
                    onEvent = { event -> handleEvent(event) }
                )
            }
        }
    }

    /**
     * 定义 UI 事件
     */
    sealed class MainUiEvent {
        data object RefreshOneWord : MainUiEvent()
        data object OpenCoinLog : MainUiEvent()
        data object OpenFarmLog : MainUiEvent()
        data object OpenD11Log : MainUiEvent()
        data object OpenOtherLog : MainUiEvent()
        data object OpenGithub : MainUiEvent()
        data object OpenErrorLog : MainUiEvent()
        data object OpenAllLog : MainUiEvent()
        data object OpenDebugLog : MainUiEvent()
        data class ToggleIconHidden(val isHidden: Boolean) : MainUiEvent()
        data object OpenCaptureLog : MainUiEvent()
        data object OpenExtend : MainUiEvent()
        data object ClearConfig : MainUiEvent()
        data object OpenDefaultSettings : MainUiEvent()
        data object ManualTrigger : MainUiEvent()
        data object ClearLogs : MainUiEvent()
        data object ExportLogs : MainUiEvent()
        data object ClearDebugCache : MainUiEvent()
        data object OpenManualTask : MainUiEvent()
        data object ExportStatistics : MainUiEvent()
        data object ImportStatistics : MainUiEvent()
    }

    /**
     * 统一处理事件
     */
    private fun handleEvent(event: MainUiEvent) {
        when (event) {
            MainUiEvent.RefreshOneWord -> viewModel.fetchOneWord()
            MainUiEvent.OpenCoinLog -> openLogFile(Files.getCoinLogFile(), "淘金币日志")
            MainUiEvent.OpenFarmLog -> openLogFile(Files.getFarmLogFile(), "芭芭农场日志")
            MainUiEvent.OpenD11Log -> openLogFile(Files.getD11LogFile(), "双11活动日志")
            MainUiEvent.OpenOtherLog -> openLogFile(Files.getOtherLogFile(), "其他日志")
            MainUiEvent.OpenGithub -> {}
            MainUiEvent.OpenErrorLog -> openLogFile(Files.getErrorLogFile(), "错误日志")
            MainUiEvent.OpenAllLog -> openLogFile(Files.getRecordLogFile(), "全部运行日志")
            MainUiEvent.OpenDebugLog -> openLogFile(Files.getDebugLogFile(), "调试日志")
            is MainUiEvent.ToggleIconHidden -> {
                val shouldHide = event.isHidden
                getSharedPreferences(PREFERENCES_KEY, MODE_PRIVATE).edit { putBoolean("is_icon_hidden", shouldHide) }
                viewModel.syncIconState(shouldHide)
                Toast.makeText(this, "设置已保存，可能需要重启桌面才能生效", Toast.LENGTH_SHORT).show()
            }

            MainUiEvent.OpenCaptureLog -> openLogFile(Files.getCaptureLogFile(), "SPY抓包日志")
            MainUiEvent.OpenExtend -> startActivity(Intent(this, ExtendActivity::class.java))
            MainUiEvent.OpenDefaultSettings -> {
                val intent = Intent(this, SettingActivity::class.java).apply {
                    putExtra("userId", "")
                    putExtra("userName", "初始任务配置")
                }
                startActivity(intent)
            }
            MainUiEvent.ManualTrigger -> {
                try {
                    // 发送一条有明确目标的有序广播，避免兼容广播重复触发全流程。
                    val intent = Intent("com.taobao.taobao.taotaosign.execute").apply {
                        setPackage("com.taobao.taobao")
                        putExtra("task", "ALL_TASKS")
                        putExtra(com.mangi.taotaosign.util.BroadcastDiagnostics.EXTRA_ID, java.util.UUID.randomUUID().toString())
                    }
                    val diagnosticId = intent.getStringExtra(com.mangi.taotaosign.util.BroadcastDiagnostics.EXTRA_ID)
                    val gate = IndependentReplyGate(diagnosticId!!)
                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                    val callback = object : android.os.ResultReceiver(handler) {
                        override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                            if (!gate.accept(resultData?.getString(com.mangi.taotaosign.util.HostCommandReply.REQUEST_ID))) return
                            val reply = resultData?.getString(com.mangi.taotaosign.util.HostCommandReply.DATA).orEmpty()
                            val message = if (resultCode == Activity.RESULT_OK && reply.startsWith("STARTED:")) {
                                "已开始全流程任务"
                            } else {
                                "未能启动：${reply.removePrefix("REJECTED:").ifBlank { "淘宝模块未确认启动" }}"
                            }
                            ToastUtil.showToast(this@MainActivity, message)
                        }
                    }
                    val parcel = android.os.Parcel.obtain()
                    val remoteCallback = try {
                        callback.writeToParcel(parcel, 0)
                        parcel.setDataPosition(0)
                        android.os.ResultReceiver.CREATOR.createFromParcel(parcel)
                    } finally { parcel.recycle() }
                    intent.putExtra(com.mangi.taotaosign.util.HostCommandReply.REQUEST_ID, diagnosticId)
                    intent.putExtra(com.mangi.taotaosign.util.HostCommandReply.RECEIVER, remoteCallback)
                    com.mangi.taotaosign.util.BroadcastDiagnostics.log("client_send_attempt", intent.action, diagnosticId)
                    ManualRunEntry.send { sendOrderedBroadcast(intent, null, object : BroadcastReceiver() {
                        override fun onReceive(context: android.content.Context?, resultIntent: Intent?) {
                            val reply = resultData.orEmpty()
                            com.mangi.taotaosign.util.BroadcastDiagnostics.log("client_result", intent.action, diagnosticId, resultCode, reply.isNotEmpty())
                            if ((reply.startsWith("STARTED:") || reply.startsWith("REJECTED:")) && gate.accept(diagnosticId)) {
                                val message = if (resultCode == Activity.RESULT_OK && reply.startsWith("STARTED:")) "已开始全流程任务"
                                    else "未能启动：${reply.removePrefix("REJECTED:").ifBlank { "淘宝模块未确认启动" }}"
                                ToastUtil.showToast(this@MainActivity, message)
                            }
                        }
                    }, null, Activity.RESULT_CANCELED, null, null)
                        com.mangi.taotaosign.util.BroadcastDiagnostics.log("client_send_returned", intent.action, diagnosticId)
                        handler.postDelayed({
                            if (gate.accept(diagnosticId)) ToastUtil.showToast(this@MainActivity, "未收到宿主执行回执；请查看日志，未自动重发")
                        }, 8_000L)
                    }
                } catch (e: Exception) {
                    ToastUtil.showToast(this, "触发失败: ${e.message}")
                }
            }
            MainUiEvent.ClearLogs -> {
                try {
                    val logDir = java.io.File(Files.MAIN_DIR, "log")
                    val result = LogCleanup.clear(logDir)
                    val message = if (result.failures.isNotEmpty()) {
                        "清空日志未完成：已删除 ${result.deleted} 个文件；失败：${result.failures.joinToString("、")}"
                    } else if (result.deleted == 0) {
                        "没有可清空的当前日志；备份已保留"
                    } else {
                        "已清空 ${result.deleted} 个当前日志文件；备份已保留"
                    }
                    ToastUtil.showToast(this, message)
                } catch (e: Exception) {
                    ToastUtil.showToast(this, "清空日志失败: ${e.message}")
                }
            }
            MainUiEvent.ExportLogs -> {
                // 日志文件上限 7MB，塞进 Intent.EXTRA_TEXT 会触发
                // TransactionTooLargeException（Binder 1MB 限制）→ 导出直接失败。
                // 改为异步复制到 Download/桃桃签，只把路径交给分享。
                ToastUtil.showToast(this, "📤 正在导出日志…")
                Thread {
                    val msg: String = try {
                        val allLog = Files.getRecordLogFile()
                        if (!allLog.exists() || allLog.length() == 0L) {
                            "暂无日志"
                        } else {
                            val exported = Files.exportFile(allLog, true)
                            if (exported != null) "✅ 已导出: ${exported.absolutePath}"
                            else "导出失败：无法写入 Download 目录"
                        }
                    } catch (e: Exception) {
                        "导出日志失败: ${e.message}"
                    }
                    runOnUiThread { ToastUtil.showToast(this, msg) }
                }.start()
            }
            MainUiEvent.ClearDebugCache -> {
                try {
                    val cacheFile = java.io.File(Files.CONFIG_DIR, "spy_cache.json")
                    if (cacheFile.exists()) cacheFile.delete()
                    ToastUtil.showToast(this, "✨ 调试缓存已清空")
                } catch (e: Exception) {
                    ToastUtil.showToast(this, "清空缓存失败: ${e.message}")
                }
            }
            MainUiEvent.ClearConfig -> {
                if (Files.delFile(Files.CONFIG_DIR)) {
                    ToastUtil.showToast(this, "🙂 清空配置成功")
                    viewModel.refreshUserConfigs()
                } else {
                    ToastUtil.showToast(this, "😭 清空配置失败")
                }
            }
            MainUiEvent.OpenManualTask -> {
                startActivity(Intent(this, ManualTaskActivity::class.java))
            }
            MainUiEvent.ExportStatistics -> {
                try {
                    val activeUser = DataStore.get("activedUser", UserEntity::class.java)
                    val uid = activeUser?.userId ?: "default_tb_user"
                    val statusFile = Files.getStatusFile(uid)
                    val configFile = Files.getConfigV2File(uid)
                    val exportJson = JSONObject().apply {
                        put("userId", uid)
                        put("exportTime", System.currentTimeMillis())
                        if (statusFile != null && statusFile.exists()) {
                            put("status", JSONObject(statusFile.readText()))
                        }
                        if (configFile.exists()) {
                            put("config", JSONObject(configFile.readText()))
                        }
                    }.toString(2)

                    val exportFile = java.io.File(getExternalFilesDir(null), "statistics_backup_${uid}.json")
                    exportFile.writeText(exportJson)

                    // 同样不要整段 JSON 塞 EXTRA_TEXT（配置+状态可能超过 Binder 限制）
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "桃桃签备份已保存到：${exportFile.absolutePath}")
                        putExtra(Intent.EXTRA_SUBJECT, "桃桃签统计与配置备份-$uid")
                    }
                    startActivity(Intent.createChooser(intent, "导出统计与配置"))
                    ToastUtil.showToast(this, "📊 统计与配置已导出: ${exportFile.absolutePath}")
                } catch (e: Exception) {
                    ToastUtil.showToast(this, "导出统计失败: ${e.message}")
                }
            }
            MainUiEvent.ImportStatistics -> {
                // 写文件 + Config.load 全是阻塞 IO，原实现跑在主线程（可能 ANR）
                Thread {
                    val msg = try {
                        val cm = getSystemService(CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val clipText = cm?.primaryClip?.getItemAt(0)?.text?.toString()
                        if (!clipText.isNullOrBlank() && clipText.contains("userId") && (clipText.contains("status") || clipText.contains("config"))) {
                            val jo = JSONObject(clipText)
                            val uid = jo.optString("userId", "default_tb_user")
                            if (jo.has("status")) {
                                com.mangi.taotaosign.data.AccountStatusStore(Files.CONFIG_DIR, com.mangi.taotaosign.data.Status())
                                    .importStatus(uid, jo.getJSONObject("status").toString())
                            }
                            if (jo.has("config")) {
                                Files.getConfigV2File(uid).writeText(jo.getJSONObject("config").toString())
                            }
                            Config.load(uid)
                            "✅ 已成功从剪贴板导入统计与配置"
                        } else {
                            "请先复制导出的统计/配置JSON文本到剪贴板，再点击导入"
                        }
                    } catch (e: Exception) {
                        "导入失败: ${e.message}"
                    }
                    runOnUiThread { ToastUtil.showToast(this, msg) }
                }.start()
            }
        }
    }

    // --- 辅助方法 (替代 BaseActivity) ---

    private fun setupShizuku() {
        Shizuku.addRequestPermissionResultListener(shizukuListener)
        if (Shizuku.pingBinder() && checkSelfPermission(ShizukuProvider.PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            Shizuku.requestPermission(1234)
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasPermissions) viewModel.refreshUserConfigs()
        // 每次回前台都重新检测激活状态。
        // 否则：用户去 LSPosed 里启用模块 / 启动淘宝后再回来，界面仍显示旧结果。
        viewModel.refreshModuleStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeRequestPermissionResultListener(shizukuListener)
    }

    private fun openLogFile(logFile: File, title: String? = null) {
        try {
            if (!logFile.exists()) {
                logFile.parentFile?.mkdirs()
                logFile.writeText("[桃桃签] 日志初始化完成，等待任务调度输出...\n")
            }
        } catch (_: Exception) {}
        val intent = Intent(this, LogViewerActivity::class.java).apply {
            data = logFile.toUri()
            if (!title.isNullOrBlank()) {
                putExtra("title", title)
            }
        }
        startActivity(intent)
    }
}
