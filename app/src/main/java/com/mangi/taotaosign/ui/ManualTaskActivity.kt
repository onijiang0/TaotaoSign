package com.mangi.taotaosign.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcel
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mangi.taotaosign.data.Config
import com.mangi.taotaosign.entity.UserEntity
import com.mangi.taotaosign.hook.ActivityProbeProtocol
import com.mangi.taotaosign.task.customTasks.CustomTask
import com.mangi.taotaosign.ui.screen.ManualTaskScreen
import com.mangi.taotaosign.ui.theme.AppTheme
import com.mangi.taotaosign.ui.theme.ThemeManager
import com.mangi.taotaosign.util.DataStore
import com.mangi.taotaosign.util.FakeJumpAuditStore
import com.mangi.taotaosign.util.Files
import com.mangi.taotaosign.util.ToastUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/** One-shot task diagnostics. Host readiness and actual admission are reported separately. */
class ManualTaskActivity : ComponentActivity() {
    private var sendingTask by mutableStateOf(false)
    private val taskStates = mutableStateMapOf<String, String>()
    private var readinessMessage by mutableStateOf("正在检查淘宝模块状态…")
    private var probeMessage by mutableStateOf("")
    private var probeRequestId by mutableStateOf<String?>(null)
    private var statusJob: Job? = null
    private var d11TimeoutJob: Job? = null
    private var probeTimeoutJob: Job? = null
    private val d11Progress = D11ProgressState()
    private var d11Message by mutableStateOf("")
    private var d11Loading by mutableStateOf(false)
    private var pendingEntries by mutableStateOf<List<String>>(emptyList())
    private var evidenceEntries by mutableStateOf<List<String>>(emptyList())
    private var coinListMessage by mutableStateOf("")
    private var farmListMessage by mutableStateOf("")
    private var pendingMessage by mutableStateOf("")
    private val requests = CommandRequests()
    private val activityListMutex = Mutex()
    private val commandJobs = mutableMapOf<String, Job>()
    private var evidenceMessage by mutableStateOf("")
    private var fakeJumpTestMessage by mutableStateOf("")
    private var fakeJumpRecentLogs by mutableStateOf<List<String>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureConfigLoaded()
        setContent {
            val isDynamicColor by ThemeManager.isDynamicColor.collectAsStateWithLifecycle()
            AppTheme(dynamicColor = isDynamicColor) {
                ManualTaskScreen(
                    onBackClick = { finish() },
                    onTaskClick = { task, params -> runTask(task, params) },
                    onViewLogClick = { openRecordLog() },
                    onProbeClick = { runActivityProbe() },
                    onD11QueryClick = { queryD11Progress() },
                    d11Message = d11Message,
                    d11Loading = d11Loading,
                    pendingEntries = pendingEntries,
                    evidenceEntries = evidenceEntries,
                    coinListMessage = coinListMessage,
                    farmListMessage = farmListMessage,
                    pendingMessage = pendingMessage,
                    pendingBusy = requests.isBusy("list"),
                    evidenceBusy = requests.isBusy("evidence"),
                    coinListBusy = requests.isBusy("coin-list"),
                    farmListBusy = requests.isBusy("farm-list"),
                    evidenceMessage = evidenceMessage,
                    onPendingRefresh = { sendPendingCommand("list") },
                    onEvidenceRefresh = { sendPendingCommand("evidence") },
                    onCoinListRefresh = { sendPendingCommand("coin-list") },
                    onFarmListRefresh = { sendPendingCommand("farm-list") },
                    onPendingRelease = { sendPendingCommand("release", it) },
                    fakeJumpTestMessage = fakeJumpTestMessage,
                    fakeJumpTestBusy = requests.isBusy("fake-jump-test"),
                    fakeJumpRecentLogs = fakeJumpRecentLogs,
                    onFakeJumpTestClick = { scheme -> sendPendingCommand("fake-jump-test", scheme) },
                    onOpenFakeJumpLogClick = { openFakeJumpLog() },
                    probeMessage = probeMessage,
                    probeBusy = probeRequestId != null,
                    taskActionBusy = sendingTask,
                    taskStates = taskStates.toMap(),
                    readinessMessage = readinessMessage
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        pendingEntries = emptyList()
        evidenceEntries = emptyList()
        evidenceMessage = ""
        coinListMessage = ""
        farmListMessage = ""
        pendingMessage = "请重新查询当前账号的待核实记录"
        refreshFakeJumpAuditLogs()
        statusJob?.cancel()
        statusJob = lifecycleScope.launch {
            while (true) {
                refreshHostStatus()
                delay(2_000L)
            }
        }
    }

    override fun onStop() {
        statusJob?.cancel()
        statusJob = null
        d11TimeoutJob?.cancel()
        d11TimeoutJob = null
        probeTimeoutJob?.cancel()
        probeTimeoutJob = null
        d11Loading = false
        probeRequestId = null
        requests.clear()
        commandJobs.values.toList().forEach { it.cancel() }
        commandJobs.clear()
        super.onStop()
    }

    private fun ensureConfigLoaded() {
        com.mangi.taotaosign.model.Model.initAllModel()
        val activeUser = DataStore.get("activedUser", UserEntity::class.java)
        activeUser?.userId?.let(Config::load)
    }

    private fun sendPendingCommand(operation: String, target: String? = null) {
        val id = java.util.UUID.randomUUID().toString()
        if (!requests.begin(operation, id)) return
        if (operation == "list") pendingEntries = emptyList()
        if (operation == "evidence") { evidenceEntries = emptyList(); evidenceMessage = "正在查询…" }
        if (operation == "coin-list") coinListMessage = "正在等待只读查询…"
        if (operation == "farm-list") farmListMessage = "正在等待只读查询…"
        if (operation == "fake-jump-test") fakeJumpTestMessage = "正在淘宝进程内执行虚假跳转测试（约 1.5 秒）…"
        if (operation == "list" || operation == "release") pendingMessage = "正在等待淘宝模块回执…"
        val job = lifecycleScope.launch {
            try {
                suspend fun query(): HostReply? {
                    if (!requests.matches(operation, id)) return null
                    val intent = Intent(com.mangi.taotaosign.util.PendingCommand.ACTION).apply {
                        putExtra(com.mangi.taotaosign.util.PendingCommand.OPERATION, operation)
                        putExtra(com.mangi.taotaosign.util.PendingCommand.RECORD_ID, target)
                    }
                    return withTimeoutOrNull(15_000L) { acknowledged(intent) }
                }
                val reply = if (operation == "coin-list" || operation == "farm-list") activityListMutex.withLock { query() } else query()
                if (!requests.matches(operation, id)) return@launch
                val data = reply?.resultData.orEmpty()
                val message = when {
                    reply == null -> "查询超时：未收到淘宝模块回执，请打开淘宝后重试"
                    reply.resultCode != Activity.RESULT_OK -> data.ifBlank { "操作失败：宿主未能处理" }
                    else -> data
                }
                when (operation) {
                    "coin-list" -> coinListMessage = message.ifBlank { "查询失败：宿主未返回结果" }
                    "farm-list" -> farmListMessage = message.ifBlank { "查询失败：宿主未返回结果" }
                    "fake-jump-test" -> {
                        fakeJumpTestMessage = message.ifBlank { "测试失败：宿主未返回结果" }
                        refreshFakeJumpAuditLogs()
                    }
                    "list", "evidence" -> {
                        if (reply?.resultCode != Activity.RESULT_OK) {
                            if (operation == "list") pendingMessage = message else evidenceMessage = message
                        } else {
                            val parsed = runCatching {
                                val arr = org.json.JSONArray(data)
                                (0 until arr.length()).map { arr.getString(it) }
                            }.getOrNull()
                            val result = if (parsed == null) "查询失败：回执格式不正确" else {
                                if (operation == "list") pendingEntries = parsed else evidenceEntries = parsed
                                val label = if (operation == "list") "待核实记录" else "结算证据"
                                if (parsed.isEmpty()) "没有$label" else "共 ${parsed.size} 条$label"
                            }
                            if (operation == "list") pendingMessage = result else evidenceMessage = result
                        }
                    }
                    else -> {
                        if (reply?.resultCode == Activity.RESULT_OK) pendingEntries = pendingEntries.filterNot { it.substringBefore('|') == target }
                        pendingMessage = message
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (requests.matches(operation, id)) {
                    val message = "无法发送管理请求，请检查淘宝是否可用"
                    when (operation) {
                        "coin-list" -> coinListMessage = message
                        "farm-list" -> farmListMessage = message
                        "fake-jump-test" -> fakeJumpTestMessage = message
                        "evidence" -> evidenceMessage = message
                        else -> pendingMessage = message
                    }
                }
            } finally { requests.finish(operation, id) }
        }
        commandJobs[id] = job
        job.invokeOnCompletion { commandJobs.remove(id) }
    }

    private fun queryD11Progress() {
        val id = java.util.UUID.randomUUID().toString()
        if (!d11Progress.begin(id)) return
        d11Message = d11Progress.message
        d11Loading = true
        fun complete(result: String) {
            if (d11Progress.complete(id, result)) {
                d11Message = d11Progress.message
                d11Loading = false
            }
        }
        val callback = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (resultData?.getString(com.mangi.taotaosign.util.HostCommandReply.REQUEST_ID) != id) return
                val value = resultData.getString(com.mangi.taotaosign.util.HostCommandReply.DATA).orEmpty()
                complete(if (resultCode == Activity.RESULT_OK) value else "查询失败：宿主未能处理")
            }
        }
        try {
            val parcel = Parcel.obtain()
            val remoteCallback = try {
                callback.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                ResultReceiver.CREATOR.createFromParcel(parcel)
            } finally { parcel.recycle() }
            val intent = Intent("com.taobao.taobao.taotaosign.rpctest").apply {
                setPackage("com.taobao.taobao")
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                putExtra("method", "mtop.taobao.pentaprism.scene.query")
                putExtra("data", com.mangi.taotaosign.task.D11Task.ENTRY_SCENE_ID)
                putExtra("type", "safe_d11_bound_progress")
                putExtra(com.mangi.taotaosign.util.HostCommandReply.REQUEST_ID, id)
                putExtra(com.mangi.taotaosign.util.HostCommandReply.RECEIVER, remoteCallback)
            }
            applicationContext.sendBroadcast(intent)
            d11TimeoutJob?.cancel()
            d11TimeoutJob = lifecycleScope.launch {
                delay(20_000L)
                complete("查询超时：未收到淘宝模块回执，请打开淘宝后重试")
            }
        } catch (_: Exception) {
            complete("查询失败：无法发送查询请求，请检查淘宝是否可用")
        }
    }

    private fun runActivityProbe() {
        if (probeRequestId != null) {
            probeMessage = "验证正在进行，请稍候"
            return
        }
        val requestId = java.util.UUID.randomUUID().toString()
        val payload = "hello 淘宝"
        probeRequestId = requestId
        probeMessage = "已打开淘宝，等待指令回执；请返回本页查看结果"
        val reply = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (probeRequestId != requestId) return
                if (resultCode != Activity.RESULT_OK || resultData?.getString(ActivityProbeProtocol.REQUEST_ID) != requestId ||
                    resultData.getString(ActivityProbeProtocol.PAYLOAD) != payload) {
                    probeMessage = "验证失败：宿主回执与请求不一致"
                } else {
                    probeMessage = "验证成功：宿主已回传参数 $payload"
                }
                com.mangi.taotaosign.util.Log.record("ActivityProbe", probeMessage)
                probeRequestId = null
            }
        }
        try {
            // Parcel through the framework CREATOR so the host receives the platform
            // ResultReceiver class, not an anonymous module class it cannot load.
            val parcel = Parcel.obtain()
            val remoteReply = try {
                reply.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                ResultReceiver.CREATOR.createFromParcel(parcel)
            } finally {
                parcel.recycle()
            }
            val intent = Intent(Intent.ACTION_MAIN).apply {
                setClassName("com.taobao.taobao", "com.taobao.tao.welcome.Welcome")
                addCategory(Intent.CATEGORY_LAUNCHER)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(ActivityProbeProtocol.COMMAND, "probe")
                putExtra(ActivityProbeProtocol.REQUEST_ID, requestId)
                putExtra(ActivityProbeProtocol.PAYLOAD, payload)
                putExtra(ActivityProbeProtocol.REPLY, remoteReply)
            }
            startActivity(intent)
            probeTimeoutJob?.cancel()
            probeTimeoutJob = lifecycleScope.launch {
                delay(15_000L)
                if (probeRequestId == requestId) {
                    probeRequestId = null
                    probeMessage = "验证超时：未收到宿主回执，请检查模块是否已加载"
                    com.mangi.taotaosign.util.Log.record("ActivityProbe", probeMessage)
                }
            }
        } catch (e: Exception) {
            probeRequestId = null
            probeMessage = "无法打开淘宝：${e.message}"
        }
    }

    private fun runTask(task: CustomTask, params: Map<String, Any>) {
        if (sendingTask) {
            ToastUtil.showToast(this, "上一项启动请求正在处理中")
            return
        }
        sendingTask = true
        val appCtx = applicationContext
        ToastUtil.showToast(appCtx, "正在检查并启动：${task.displayName}")
        lifecycleScope.launch {
            try {
                var status = queryHostStatus()
                if (!status.ready) {
                    readinessMessage = "淘宝未就绪：${status.reason}，正在尝试拉起淘宝…"
                    launchHostApp()
                    status = withTimeoutOrNull(20_000L) {
                        var current = queryHostStatus()
                        while (!current.ready) {
                            readinessMessage = "淘宝未就绪：${current.reason}"
                            delay(500L)
                            current = queryHostStatus()
                        }
                        current
                    } ?: HostStatus(false, "淘宝模块在 20 秒内未就绪")
                }
                if (!status.ready) {
                    readinessMessage = "淘宝未就绪：${status.reason}"
                    if (task == CustomTask.D11_SINGLE_SELECTED) d11Message = "未能启动：${status.reason}。请刷新列表后重新选择。"
                    ToastUtil.showToast(appCtx, "未能启动：${status.reason}")
                    return@launch
                }

                val intent = Intent("com.taobao.taobao.taotaosign.execute").apply {
                    setPackage("com.taobao.taobao")
                    putExtra("task", task.name)
                    params.forEach { (key, value) ->
                        when (value) {
                            is Int -> putExtra(key, value)
                            is String -> putExtra(key, value)
                            is Boolean -> putExtra(key, value)
                        }
                    }
                }
                if (task == CustomTask.D11_SINGLE_GOODS || task == CustomTask.D11_SINGLE_WANDER || task == CustomTask.D11_SINGLE_SELECTED) {
                    d11Progress.singleSubmitted(task.name, System.currentTimeMillis())
                    d11Message = d11Progress.message
                    d11Loading = false
                }
                if (task == CustomTask.COIN_SINGLE_SELECTED) coinListMessage = "已提交启动请求，请刷新列表查看最新进度"
                if (task == CustomTask.FARM_SINGLE_SELECTED) farmListMessage = "已提交启动请求，请刷新列表查看最新进度"
                val reply = withTimeoutOrNull(8_000L) { acknowledged(intent) }
                when {
                    reply == null -> {
                        if (d11Progress.singleStartFailed(task.name, "未收到宿主执行回执，请查看日志")) d11Message = d11Progress.message
                        ToastUtil.showToast(appCtx, "未收到宿主执行回执；请查看日志，未自动重发")
                    }
                    reply.resultCode == Activity.RESULT_OK && reply.resultData.startsWith("STARTED:") -> {
                        taskStates[task.name] = "RUNNING"
                        ToastUtil.showToast(appCtx, "已开始：${task.displayName}")
                        refreshHostStatus()
                    }
                    else -> {
                        val reason = reply.resultData.removePrefix("REJECTED:").ifBlank { "宿主拒绝启动任务" }
                        if (d11Progress.singleStartFailed(task.name, displayReason(reason))) d11Message = d11Progress.message
                        ToastUtil.showToast(appCtx, "未能启动：${displayReason(reason)}")
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (d11Progress.singleStartFailed(task.name, "启动过程出错，请查看日志")) d11Message = d11Progress.message
                ToastUtil.showToast(appCtx, "启动失败：${e.message}")
            } finally {
                sendingTask = false
            }
        }
    }

    private data class HostReply(val resultCode: Int, val resultData: String)
    private data class HostStatus(val ready: Boolean, val reason: String)

    private fun displayReason(reason: String): String = when {
        reason.startsWith("Another task is already running") -> "已有任务正在运行"
        reason.startsWith("Cooling down") -> "任务处于冷却期，请稍后重试"
        reason.startsWith("Taobao account/session") -> "淘宝账号或会话尚未就绪"
        reason.startsWith("Taobao activity credential ASAC") -> "尚未获取活动凭据，请先在淘宝打开对应活动页"
        reason.startsWith("Task was cancelled") -> "任务已取消"
        else -> reason
    }

    private suspend fun acknowledged(intent: Intent): HostReply = suspendCancellableCoroutine { continuation ->
        intent.setPackage("com.taobao.taobao")
        intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        val diagnosticId = java.util.UUID.randomUUID().toString()
        val gate = IndependentReplyGate(diagnosticId)
        val diagnosticAction = intent.action
        intent.putExtra(com.mangi.taotaosign.util.BroadcastDiagnostics.EXTRA_ID, diagnosticId)
        val callback = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                val id = resultData?.getString(com.mangi.taotaosign.util.HostCommandReply.REQUEST_ID)
                if (!gate.accept(id)) return
                val data = resultData?.getString(com.mangi.taotaosign.util.HostCommandReply.DATA).orEmpty()
                com.mangi.taotaosign.util.BroadcastDiagnostics.log("client_independent_result", diagnosticAction, diagnosticId, resultCode, data.isNotEmpty())
                if (continuation.isActive) continuation.resume(HostReply(resultCode, data))
            }
        }
        val parcel = Parcel.obtain()
        val remoteCallback = try {
            callback.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            ResultReceiver.CREATOR.createFromParcel(parcel)
        } finally { parcel.recycle() }
        intent.putExtra(com.mangi.taotaosign.util.HostCommandReply.REQUEST_ID, diagnosticId)
        intent.putExtra(com.mangi.taotaosign.util.HostCommandReply.RECEIVER, remoteCallback)
        com.mangi.taotaosign.util.BroadcastDiagnostics.log("client_send_attempt", intent.action, diagnosticId)
        continuation.invokeOnCancellation {
            com.mangi.taotaosign.util.BroadcastDiagnostics.log("client_cancelled_or_timeout", intent.action, diagnosticId)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                com.mangi.taotaosign.util.BroadcastDiagnostics.log("client_result", diagnosticAction, diagnosticId, resultCode, !resultData.isNullOrEmpty())
                val data = resultData.orEmpty()
                val valid = if (diagnosticAction == "com.taobao.taobao.taotaosign.status") {
                    runCatching { org.json.JSONObject(data).has("ready") }.getOrDefault(false)
                } else data.startsWith("STARTED:") || data.startsWith("REJECTED:")
                if (valid && gate.accept(diagnosticId) && continuation.isActive) continuation.resume(HostReply(resultCode, data))
            }
        }
        applicationContext.sendOrderedBroadcast(intent, null, receiver, null, Activity.RESULT_CANCELED, null, null)
        com.mangi.taotaosign.util.BroadcastDiagnostics.log("client_send_returned", diagnosticAction, diagnosticId)
    }

    private suspend fun queryHostStatus(): HostStatus {
        val reply = withTimeoutOrNull(3_000L) {
            acknowledged(Intent("com.taobao.taobao.taotaosign.status"))
        } ?: return HostStatus(false, "未收到淘宝模块状态回执")
        val payload = try {
            org.json.JSONObject(reply.resultData)
        } catch (_: Exception) {
            return HostStatus(false, "淘宝状态回执格式无效")
        }
        payload.optJSONObject("states")?.let { states ->
            val keys = states.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val entry = states.optJSONObject(id)
                val state = entry?.optString("state", "IDLE") ?: "IDLE"
                taskStates[id] = state
                if (d11Progress.observeSingleStatus(id, state, entry?.optString("message", "").orEmpty(), entry?.optLong("updatedAt", 0L) ?: 0L)) {
                    d11Message = d11Progress.message
                    d11Loading = false
                }
            }
        }
        val ready = payload.optBoolean("ready") && reply.resultCode == Activity.RESULT_OK
        val reason = payload.optString("reason", if (ready) "Ready" else "淘宝模块尚未就绪")
        readinessMessage = if (ready) "淘宝模块就绪" else "淘宝未就绪：$reason"
        return HostStatus(ready, reason)
    }

    private suspend fun refreshHostStatus() {
        try {
            queryHostStatus()
        } catch (_: Exception) {
            readinessMessage = "无法获取淘宝模块状态"
        }
    }

    private fun launchHostApp() {
        val launchIntent = packageManager.getLaunchIntentForPackage("com.taobao.taobao")
            ?: error("找不到淘宝启动入口")
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launchIntent)
    }

    private fun refreshFakeJumpAuditLogs() {
        lifecycleScope.launch(Dispatchers.IO) {
            val lines = runCatching { FakeJumpAuditStore.readRecent(5) }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                fakeJumpRecentLogs = lines
            }
        }
    }

    private fun openFakeJumpLog() {
        val logFile = Files.getFakeJumpLogFile()
        if (!logFile.exists()) {
            ToastUtil.showToast(this, "虚假跳转落盘日志尚未生成")
            return
        }
        startActivity(
            Intent(this, LogViewerActivity::class.java).apply {
                data = logFile.toUri()
                putExtra("title", "虚假跳转落盘日志")
            }
        )
    }

    private fun openRecordLog() {
        val logFile = Files.getRecordLogFile()
        if (!logFile.exists()) {
            ToastUtil.showToast(this, "日志文件尚未生成")
            return
        }
        startActivity(Intent(this, LogViewerActivity::class.java).apply { data = logFile.toUri() })
    }
}
