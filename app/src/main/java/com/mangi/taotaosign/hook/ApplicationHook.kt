package com.mangi.taotaosign.hook



import com.mangi.taotaosign.util.WakeLockManager

import com.mangi.taotaosign.util.FakeJumpCoordinator

import com.mangi.taotaosign.util.PermissionUtil

import com.mangi.taotaosign.task.customTasks.CustomTask

import com.mangi.taotaosign.task.customTasks.ManualTask

import android.app.AlarmManager

import android.app.PendingIntent

import java.util.Locale

import java.util.TimeZone



import android.annotation.SuppressLint

import android.app.Activity

import android.app.Application

import android.app.Service

import android.content.BroadcastReceiver

import android.content.Context

import android.content.Intent

import android.content.IntentFilter

import android.content.pm.PackageInfo

import android.os.Build

import android.os.Bundle

import android.os.Handler

import android.os.Looper

import de.robv.android.xposed.XC_MethodHook

import de.robv.android.xposed.XSharedPreferences

import de.robv.android.xposed.XposedBridge

import de.robv.android.xposed.XposedHelpers

import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam

import com.mangi.taotaosign.BuildConfig

import com.mangi.taotaosign.TaotaoSignApplication

import com.mangi.taotaosign.data.Config

import com.mangi.taotaosign.data.General

import com.mangi.taotaosign.data.Status

import com.mangi.taotaosign.data.Status.Companion.load

import com.mangi.taotaosign.data.Status.Companion.save

import com.mangi.taotaosign.entity.HostVersion

import com.mangi.taotaosign.hook.Toast.show

import com.mangi.taotaosign.hook.keepalive.SmartSchedulerManager

import com.mangi.taotaosign.hook.keepalive.SmartSchedulerManager.cleanup

import com.mangi.taotaosign.hook.keepalive.SmartSchedulerManager.schedule

import com.mangi.taotaosign.hook.rpc.bridge.MtopBridge

import com.mangi.taotaosign.hook.rpc.bridge.RpcBridge

import com.mangi.taotaosign.hook.rpc.bridge.RpcVersion

import com.mangi.taotaosign.hook.rpc.debug.DebugRpc

import com.mangi.taotaosign.hook.rpc.intervallimit.RpcIntervalLimit.clearIntervalLimit

import com.mangi.taotaosign.model.BaseModel

import com.mangi.taotaosign.model.BaseModel.Companion.checkInterval

import com.mangi.taotaosign.model.BaseModel.Companion.debugMode

import com.mangi.taotaosign.model.BaseModel.Companion.destroyData

import com.mangi.taotaosign.model.BaseModel.Companion.newRpc
import com.mangi.taotaosign.model.BaseModel.Companion.rawLogNoMask

import com.mangi.taotaosign.model.BaseModel.Companion.sendHookData

import com.mangi.taotaosign.model.BaseModel.Companion.sendHookDataUrl

import com.mangi.taotaosign.model.BaseModel.Companion.wakenAtTimeList

import com.mangi.taotaosign.model.Model

import com.mangi.taotaosign.task.MainTask

import com.mangi.taotaosign.task.ModelTask.Companion.stopAllTask

import com.mangi.taotaosign.task.TaskRunnerAdapter
import com.mangi.taotaosign.task.TaskRunState

import com.mangi.taotaosign.util.AssetUtil
import com.mangi.taotaosign.util.AssetUtil.copyStorageSoFileToPrivateDir

import com.mangi.taotaosign.util.AssetUtil.dexkitDestFile

import com.mangi.taotaosign.util.DataStore.init

import com.mangi.taotaosign.util.Files

import com.mangi.taotaosign.util.GlobalThreadPools.execute

import com.mangi.taotaosign.util.GlobalThreadPools.shutdownAndRestart

import com.mangi.taotaosign.util.Log

import com.mangi.taotaosign.util.Log.printStackTrace

import com.mangi.taotaosign.util.Log.record

import com.mangi.taotaosign.util.ModuleStatus

import com.mangi.taotaosign.util.Notify

import com.mangi.taotaosign.util.Notify.stop

import com.mangi.taotaosign.util.StatusManager.updateStatus

import com.mangi.taotaosign.util.TimeUtil

import com.mangi.taotaosign.util.maps.UserMap

import com.mangi.taotaosign.util.maps.UserMap.currentUid

import io.github.libxposed.api.XposedInterface

import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam

import java.io.File

import java.lang.AutoCloseable

import java.lang.reflect.InvocationTargetException

import java.lang.reflect.Member

import java.lang.reflect.Method

import java.util.Calendar

import kotlin.concurrent.Volatile



class ApplicationHook {

    var xposedInterface: XposedInterface? = null



    private object BroadcastActions {

        const val RESTART: String = "com.taobao.taobao.taotaosign.restart"

        const val RE_LOGIN: String = "com.taobao.taobao.taotaosign.reLogin"

        const val STATUS: String = "com.taobao.taobao.taotaosign.status"

        const val RPC_TEST: String = "com.taobao.taobao.taotaosign.rpctest"

        const val EXECUTE: String = "com.taobao.taobao.taotaosign.execute"

    }



    private object HostClasses {

        const val APPLICATION: String = "com.taobao.tao.TaobaoApplication"

        const val LAUNCHER_ACTIVITY: String = "com.taobao.tao.welcome.Welcome"

        const val SERVICE: String = "android.app.Service"

        const val LOADED_APK: String = "android.app.LoadedApk"

    }



    private class TaskLock : AutoCloseable {

        private val acquired: Boolean



        init {

            synchronized(taskLock) {

                if (isTaskRunning) {

                    acquired = false

                    throw IllegalStateException("任务已在运行中")

                }

                isTaskRunning = true

                acquired = true

            }

        }



        override fun close() {

            if (acquired) {

                synchronized(taskLock) {

                    isTaskRunning = false

                }

            }

        }

    }



    // --- 入口方法 ---

    fun loadPackage(lpparam: PackageLoadedParam) {

        if (General.PACKAGE_NAME != lpparam.packageName) return

        handleHookLogic(

            lpparam.classLoader,

            lpparam.packageName,

            lpparam.applicationInfo.sourceDir,

            lpparam

        )

    }



    fun loadPackageCompat(lpparam: LoadPackageParam) {

        if (General.PACKAGE_NAME != lpparam.packageName) return

        val apkPath: String = (if (lpparam.appInfo != null) lpparam.appInfo.sourceDir else null)!!

        handleHookLogic(lpparam.classLoader, lpparam.packageName, apkPath, lpparam)

    }



    @SuppressLint("PrivateApi")

    private fun handleHookLogic(loader: ClassLoader?, packageName: String, apkPath: String, rawParam: Any?) {

        // 1. 严格进程检查：非手机淘宝主进程立即返回，绝不执行任何初始化
        resolveProcessName(rawParam)
        if (!shouldHookProcess()) return

        classLoader = loader

        // 2. 初始化配置读取
        val prefs = XSharedPreferences(General.MODULE_PACKAGE_NAME, TaotaoSignApplication.PREFERENCES_KEY)
        prefs.makeWorldReadable()



        init(Files.CONFIG_DIR)

        if (isHooked) return

        isHooked = true



        // 3. 基础环境 Hook

        ModuleStatus.detectFramework(classLoader!!)

        // 写入真实激活证据：带上当前进程 pid、进程启动时刻与模块版本号，
        // 让 UI 侧能校验「写这条证据的进程是否还活着、是否同版本」，避免旧证据冒充已激活。
        updateStatus(
            framework = ModuleStatus.detectFramework(classLoader!!),
            packageName = packageName ?: "com.taobao.taobao",
            version = hostVersion.toString(),
            api = xposedApiVersion(),
            pid = android.os.Process.myPid(),
            startElapsedRealtime = android.os.SystemClock.elapsedRealtime(),
            moduleVersionCode = BuildConfig.VERSION_CODE
        )



        // 4. 挂载 Mtop SPY 抓包与 asac 提取 (对齐原版 Main.java hookMtopSpy)

        applyCapturePrivacyMode()

        hookMtopSpy(classLoader!!)

        hookJumpSpy(classLoader!!)

        hookFakeJumpInterceptor()



        // 5. 核心生命周期 Hook: 对齐原版 Instrumentation.callApplicationOnCreate

        hookApplicationCreate(packageName)

        hookLauncherResume()

        hookActivityProbe()

    }



    private fun hookActivityProbe() {
        val deduplicator = ActivityProbeDeduplicator()
        val hook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                try {
                    val activity = param.args.getOrNull(0) as? Activity ?: return
                    if (activity.javaClass.name != "com.taobao.tao.welcome.Welcome") return
                    val intent = (param.args.getOrNull(1) as? Intent) ?: activity.intent ?: return
                    val probe = ActivityProbeProtocol.validate(
                        intent.getStringExtra(ActivityProbeProtocol.COMMAND),
                        intent.getStringExtra(ActivityProbeProtocol.REQUEST_ID),
                        intent.getStringExtra(ActivityProbeProtocol.PAYLOAD)
                    ) ?: return
                    @Suppress("DEPRECATION")
                    val reply = intent.getParcelableExtra<android.os.ResultReceiver>(ActivityProbeProtocol.REPLY) ?: return
                    if (!deduplicator.claim(probe.first)) return
                    intent.removeExtra(ActivityProbeProtocol.COMMAND)
                    intent.removeExtra(ActivityProbeProtocol.REPLY)
                    val result = Bundle().apply {
                        putString(ActivityProbeProtocol.REQUEST_ID, probe.first)
                        putString(ActivityProbeProtocol.PAYLOAD, probe.second)
                    }
                    reply.send(Activity.RESULT_OK, result)
                    record(TAG, "Activity probe reply sent: ${probe.first}")
                } catch (t: Throwable) {
                    Log.printStackTrace(TAG, "Activity probe error", t)
                }
            }
        }
        try {
            XposedBridge.hookAllMethods(android.app.Instrumentation::class.java, "callActivityOnCreate", hook)
            XposedBridge.hookAllMethods(android.app.Instrumentation::class.java, "callActivityOnNewIntent", hook)
        } catch (t: Throwable) {
            Log.printStackTrace(TAG, "Activity probe hook failed", t)
        }
    }

    private fun resolveProcessName(rawParam: Any?) {

        if (rawParam is LoadPackageParam) {

            finalProcessName = rawParam.processName

        } else if (rawParam is PackageLoadedParam) {

            finalProcessName = XposedEnv.processName

        }

    }



    private fun shouldHookProcess(): Boolean {

        return General.PACKAGE_NAME == finalProcessName

    }







    /**

     * 对齐原版 Main.java: hook Instrumentation.callApplicationOnCreate

     * 确保宿主 Application 与 mtopsdk 完全初始化就绪后再启动任务

     */

    private fun hookApplicationCreate(packageName: String?) {

        try {

            XposedHelpers.findAndHookMethod(

                "android.app.Instrumentation",

                classLoader,

                "callApplicationOnCreate",

                Application::class.java,

                object : XC_MethodHook() {

                    override fun afterHookedMethod(param: MethodHookParam) {

                        try {

                            val app = param.args[0] as Application

                            handleApplicationCreated(app, packageName)

                        } catch (t: Throwable) {

                            Log.printStackTrace(TAG, "callApplicationOnCreate afterHookedMethod error", t)

                        }

                    }

                }

            )

        } catch (e: Throwable) {

            Log.error(TAG, "Hook Instrumentation.callApplicationOnCreate failed, fallback to attach: ${e.message}")

            hookApplicationAttach(packageName)

        }

    }



    private fun handleApplicationCreated(app: Application, packageName: String?) {

        try {

            appContext = app

            classLoader = app.classLoader

            mainHandler = Handler(Looper.getMainLooper())

            Log.init(app)

            AriverRuntimeDiagnostic.start(app.classLoader)

            ensureScheduler()

            initVersionInfo(packageName)

            loadLibs()

            AsacManager.load(app)



            record(TAG, "🚀 桃桃签核心已挂载，宿主淘宝环境就绪")



            if (!init) {

                if (initHandler()) init = true

            }



            // 监听前台生命周期

            hookForeground(app)



            // 启动延迟窗口 (对齐原版 Main.java startBootDelay)

            startBootDelay(app)

        } catch (t: Throwable) {

            Log.printStackTrace(TAG, "handleApplicationCreated error", t)

        }

    }



    private fun hookApplicationAttach(packageName: String?) {

        try {

            XposedHelpers.findAndHookMethod(

                Application::class.java,

                "attach",

                Context::class.java,

                object : XC_MethodHook() {

                    override fun afterHookedMethod(param: MethodHookParam) {

                        try {

                            val context = param.args[0] as Context? ?: return

                            appContext = context

                            mainHandler = Handler(Looper.getMainLooper())

                            Log.init(context)

                            ensureScheduler()

                            initVersionInfo(packageName)

                            loadLibs()

                            AsacManager.load(context)



                            if (!init) {

                                if (initHandler()) init = true

                            }

                        } catch (t: Throwable) {

                            Log.printStackTrace(TAG, "afterHookedMethod attach error", t)

                        }

                    }

                }

            )

        } catch (e: Throwable) {

            Log.printStackTrace(TAG, "Hook attach failed", e)

        }

    }



    // SPY 日志短窗口去重缓存 (E1 规范: 消除重复挂载引起的双份打印)
    private val spyReqDedup = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val spyRespDedup = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun maskToken(str: String): String {
        return CapturePrivacy.sanitize(str)
    }

    private fun isSpyDuplicate(map: java.util.concurrent.ConcurrentHashMap<String, Long>, key: String): Boolean {
        val now = System.currentTimeMillis()
        val last = map[key]
        if (last != null && now - last < 150L) {
            return true
        }
        map[key] = now
        if (map.size > 200) {
            val it = map.entries.iterator()
            while (it.hasNext()) {
                if (now - it.next().value > 1500L) it.remove()
            }
        }
        return false
    }

    /**

     * Mtop 抓包与 asac 提取 (完全对齐原版 Main.java hookMtopSpy)

     */

    /**
     * 把「测试模式：关闭日志脱敏」开关接到 CapturePrivacy 上。
     *
     * 默认关闭。开启后所有抓包/RPC 日志写原始值，并在日志开头留一条醒目标记，
     * 避免日后拿到明文日志时误以为是脱敏失效的缺陷。
     */
    private fun applyCapturePrivacyMode() {
        CapturePrivacy.setBypassProvider {
            try {
                rawLogNoMask.value && RawLogLease.isActive(
                    RawLogLease.fileForUser(com.mangi.taotaosign.data.Config.getLoadedUserId()),
                    System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime(), RawLogLease.bootId()
                )
            } catch (_: Exception) { false }
        }
        if (try { rawLogNoMask.value && RawLogLease.isActive(
                RawLogLease.fileForUser(com.mangi.taotaosign.data.Config.getLoadedUserId()),
                System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime(), RawLogLease.bootId())
            } catch (_: Exception) { false }) {
            Log.capture("!!!!! [NO-MASK] 测试模式已开启：日志写原始凭证，不脱敏 !!!!!")
        }
    }

    private fun hookMtopSpy(loader: ClassLoader) {

        hookMtopAsyncResponse(loader)

        try {

            val mbC = loader.loadClass("mtopsdk.mtop.intf.MtopBuilder")

            val spyHook = object : XC_MethodHook() {

                override fun beforeHookedMethod(param: MethodHookParam) {

                    try {

                        var req: Any? = null

                        for (fl in param.thisObject.javaClass.fields) {

                            try {

                                val v = fl.get(param.thisObject)

                                if (v != null && !v.javaClass.isPrimitive) {

                                    XposedHelpers.callMethod(v, "getApiName")

                                    req = v

                                    break

                                }

                            } catch (_: Throwable) {}

                        }

                        if (req == null) return

                        val api = XposedHelpers.callMethod(req, "getApiName") as? String ?: return

                        val data = XposedHelpers.callMethod(req, "getData")?.toString() ?: ""



                        // 提取 asac

                        val ai = data.indexOf("\"asac\":\"")

                        if (ai >= 0) {

                            val vv = data.substring(ai + 8, Math.min(data.length, ai + 38))

                            val e = vv.indexOf('"')

                            if (e > 0) {

                                val na = vv.substring(0, e)

                                AsacManager.updateAsac(appContext, na)

                            }

                        }



                        // 普通模式只提取凭据，不记录请求正文。
                        if (!debugMode.value) return
                        // 记录 SPY 日志 (E1去重 + E2敏感脱敏)

                        if (!AriverRuntimeDiagnostic.isSchemaOnlyActive() && (debugMode.value || (!api.startsWith("mtop.taobao.log") && !api.contains("behavior.report")

                            && !api.contains("accs.") && !api.lowercase().contains("gettimestamp")))) {

                            val isDebug = debugMode.value

                            if (isDebug || api.contains("coingame") || api.contains("farm") || api.contains("pentaprism") || api.contains("orchard") || api.contains("novel") || api.contains("book") || api.contains("hub") || api.contains("content") || api.contains("gaia") || api.contains("task")) {

                                val dedupKey = "$api:${data.hashCode()}"
                                // 去重始终生效：抓包模式下同样只保留一份，避免重复挂载产生双份日志
                                if (!isSpyDuplicate(spyReqDedup, dedupKey)) {
                                    CaptureSession.sync(isDebug)
                                    val sanitizedData = maskToken(data)
                                    val safeData = if (isDebug) sanitizedData else sanitizedData.take(300)
                                    val line = "[SPY-REQ] $api $safeData"
                                    Log.capture(line)
                                    if (isDebug && !AutomatedTrafficGuard.isAutomatedTraffic(api)) {
                                        Log.manualCapture(line)
                                    }
                                }

                            }

                        }

                    } catch (_: Throwable) {}

                }



                override fun afterHookedMethod(param: MethodHookParam) {

                    try {

                        if (!MtopObservationPolicy.capturePayload(debugMode.value, AriverRuntimeDiagnostic.isSchemaOnlyActive())) return

                        val resp = param.result ?: return

                        var req: Any? = null

                        for (fl in param.thisObject.javaClass.fields) {

                            try {

                                val v = fl.get(param.thisObject)

                                if (v != null) {

                                    XposedHelpers.callMethod(v, "getApiName")

                                    req = v

                                    break

                                }

                            } catch (_: Throwable) {}

                        }

                        if (req == null) return

                        val api = XposedHelpers.callMethod(req, "getApiName")?.toString() ?: return

                        if (param.method.name == "syncRequest") AriverRuntimeDiagnostic.captureResponse(api, resp, "sync")

                        if (AriverRuntimeDiagnostic.isSchemaOnlyActive()) return

                        val isDebug = debugMode.value

                        if (isDebug || api.contains("coingame") || api.contains("farm") || api.contains("pentaprism") || api.contains("orchard") || api.contains("novel") || api.contains("book") || api.contains("hub") || api.contains("content") || api.contains("gaia") || api.contains("task")) {

                            val raw = XposedHelpers.callMethod(resp, "getBytedata")

                            if (raw is ByteArray && raw.isNotEmpty() && (isDebug || raw.size <= 300000)) {

                                val body = String(raw, Charsets.UTF_8)

                                val maxLen = if (isDebug) body.length else SpyResponseCapture.limit(api)

                                val dedupKey = "$api:${raw.size}:${raw.take(30).hashCode()}"
                                if (!isSpyDuplicate(spyRespDedup, dedupKey)) {
                                    CaptureSession.sync(isDebug)
                                    val sanitizedBody = maskToken(body)
                                    val safeBody = if (isDebug) sanitizedBody else sanitizedBody.take(maxLen)
                                    val line = "[SPY-RESP] $api $safeBody"
                                    Log.capture(line)
                                    if (isDebug && !AutomatedTrafficGuard.isAutomatedTraffic(api)) {
                                        Log.manualCapture(line)
                                    }
                                }

                            }

                        }

                    } catch (_: Throwable) {}

                }

            }



            for (m in mbC.declaredMethods) {

                if (m.name == "asyncRequest" || m.name == "syncRequest") {

                    XposedBridge.hookMethod(m, spyHook)

                }

            }

            Log.capture("🔍 SPY✅ Mtop 抓包监听挂载成功")

        } catch (t: Throwable) {

            Log.error(TAG, "hookMtopSpy 失败: ${t.message}")

        }

    }



    /**

     * 抓取跳转链接功能 (Activity 跳转与 WebView 加载拦截记录，支持调试模式抓取)

     */

    /**
     * Observe the native Taobao Mtop async completion callback without mutating it.
     * asyncRequest returns an ApiID immediately; the response arrives in onFinished.
     */
    private fun hookMtopAsyncResponse(loader: ClassLoader) {
        try {
            val proxyClass = loader.loadClass("mtopsdk.mtop.common.listener.MtopBaseListenerProxy")
            val finishMethod = proxyClass.declaredMethods.firstOrNull { method ->
                method.name == "onFinished" && method.parameterTypes.size == 2 &&
                    method.parameterTypes[0].name.endsWith("MtopFinishEvent") &&
                    method.parameterTypes[1] == Any::class.java
            } ?: throw NoSuchMethodException("MtopBaseListenerProxy.onFinished(MtopFinishEvent, Object)")

            XposedBridge.hookMethod(finishMethod, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!MtopObservationPolicy.capturePayload(debugMode.value, AriverRuntimeDiagnostic.isSchemaOnlyActive())) return
                    AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.HIT)
                    try {
                        val event = param.args?.firstOrNull() ?: run { AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.EVENT_MISSING); return }
                        val response = XposedHelpers.callMethod(event, "getMtopResponse") ?: run { AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.RESPONSE_MISSING); return }
                        AriverRuntimeDiagnostic.correlateProxyResponse(response)
                        AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.RESPONSE_PRESENT)
                        val request = XposedHelpers.callMethod(response, "getApi") ?: run { AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.API_MISSING); return }
                        val api = if (request is String) request else XposedHelpers.callMethod(request, "getApiName")?.toString() ?: return
                        AriverRuntimeDiagnostic.captureResponse(api, response, "proxy")
                        if (AriverRuntimeDiagnostic.isSchemaOnlyActive()) return
                        if (!debugMode.value && (api.startsWith("mtop.taobao.log") || api.contains("behavior.report") ||
                            api.contains("accs.") || api.lowercase().contains("gettimestamp"))) { AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.FILTERED); return }
                        if (!(debugMode.value || api.contains("coingame") || api.contains("farm") ||
                                    api.contains("pentaprism") || api.contains("orchard") ||
                                    api.contains("novel") || api.contains("book") ||
                                    api.contains("hub") || api.contains("content") ||
                                    api.contains("gaia") || api.contains("task"))) { AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.FILTERED); return }

                        val raw = XposedHelpers.callMethod(response, "getBytedata") as? ByteArray ?: run { AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.BYTES_EMPTY); return }
                        if (raw.isEmpty()) { AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.BYTES_EMPTY); return }
                        if (!debugMode.value && raw.size > 300000) { AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.BYTES_TOO_LARGE); return }
                        val body = String(raw, Charsets.UTF_8)
                        val maxLen = if (debugMode.value) body.length else SpyResponseCapture.limit(api)
                        val dedupKey = "$api:${raw.size}:${raw.take(30).hashCode()}"
                        if (!isSpyDuplicate(spyRespDedup, dedupKey)) {
                            CaptureSession.sync(debugMode.value)
                            val sanitizedBody = maskToken(body)
                            val line = "[SPY-RESP] $api ${if (debugMode.value) sanitizedBody else sanitizedBody.take(maxLen)}"
                            Log.capture(line)
                            if (debugMode.value && !AutomatedTrafficGuard.isAutomatedTraffic(api)) {
                                Log.manualCapture(line)
                            }
                            AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.LOGGED)
                        } else {
                            AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.DUPLICATE)
                        }
                    } catch (_: Throwable) {
                        AriverRuntimeDiagnostic.countResponse(ResponseCaptureCounters.Stage.ERROR)
                        // Observation failures must never affect Taobao's callback chain.
                    }
                }
            })
            Log.capture("Mtop async response observer hooked: MtopBaseListenerProxy.onFinished")
        } catch (t: Throwable) {
            Log.error(TAG, "Mtop async response observer unavailable: ${t.message}")
        }
    }

    private fun hookJumpSpy(loader: ClassLoader) {
        // Observation only: never replace, alter, or block the original call.
        try {
            XposedBridge.hookAllMethods(Activity::class.java, "startActivity", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    try {
                        if (!debugMode.value || param.hasThrowable()) return
                        val intent = param.args.firstOrNull() as? Intent ?: return
                        if (try { intent.hasExtra(FakeJumpCoordinator.EXTRA_FAKE_JUMP_TOKEN) } catch (_: Throwable) { false }) {
                            return
                        }
                        CaptureSession.sync(true)
                        val url = intent.dataString?.let(CapturePrivacy::sanitize) ?: "[无数据地址]"
                        val line = "[SPY-JUMP] ${param.thisObject.javaClass.name} -> $url"
                        Log.capture(line)
                        if (!AutomatedTrafficGuard.isAutomatedTraffic()) {
                            Log.manualCapture(line)
                        }
                    } catch (_: Throwable) { }
                }
            })
            XposedBridge.hookAllMethods(android.webkit.WebView::class.java, "loadUrl", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    try {
                        if (!debugMode.value || param.hasThrowable()) return
                        val url = param.args.firstOrNull() as? String ?: return
                        CaptureSession.sync(true)
                        val line = "[SPY-WEBVIEW] ${CapturePrivacy.sanitize(url)}"
                        Log.capture(line)
                        if (!AutomatedTrafficGuard.isAutomatedTraffic()) {
                            Log.manualCapture(line)
                        }
                    } catch (_: Throwable) { }
                }
            })
        } catch (t: Throwable) {
            Log.error(TAG, "页面观察监听不可用: ${t.javaClass.simpleName}")
        }
    }

    private fun hookFakeJumpInterceptor() {
        val interceptor = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    val retType = (param.method as? java.lang.reflect.Method)?.returnType
                    if (retType != null && retType.isPrimitive && retType != Void.TYPE) return
                    val intent = param.args.firstOrNull { it is Intent } as? Intent ?: return
                    val token = try {
                        intent.getStringExtra(FakeJumpCoordinator.EXTRA_FAKE_JUMP_TOKEN)
                    } catch (_: Throwable) {
                        null
                    }
                    val uri = try {
                        intent.dataString
                    } catch (_: Throwable) {
                        null
                    }
                    if (FakeJumpCoordinator.shouldIntercept(token, uri, Thread.currentThread().id)) {
                        param.result = null
                        return
                    }
                } catch (_: Throwable) {
                    // Fail open: never interfere with normal Activity launches on unexpected errors.
                }
            }
        }

        val startActivityHooked = try {
            XposedBridge.hookAllMethods(Activity::class.java, "startActivity", interceptor).isNotEmpty()
        } catch (t: Throwable) {
            Log.error(TAG, "虚假跳转拦截器挂载失败(startActivity): ${t.javaClass.simpleName}")
            false
        }

        val startActivityForResultHooked = try {
            XposedBridge.hookAllMethods(Activity::class.java, "startActivityForResult", interceptor).isNotEmpty()
        } catch (t: Throwable) {
            Log.error(TAG, "虚假跳转拦截器挂载失败(startActivityForResult): ${t.javaClass.simpleName}")
            false
        }

        try {
            XposedBridge.hookAllMethods(android.app.Instrumentation::class.java, "execStartActivity", interceptor)
        } catch (t: Throwable) {
            Log.debug(TAG, "虚假跳转拦截器(execStartActivity)不可用: ${t.javaClass.simpleName}")
        }

        if (startActivityHooked && startActivityForResultHooked) {
            FakeJumpCoordinator.markHookInstalled()
        }
    }





    private var bootWake = false

    private var bootDone = false

    private var bootAt = 0L



    /**

     * 宿主冷启动延迟等待窗口 (对齐原版 Main.java startBootDelay)

     * 等待 8 秒登录态就绪，若期间用户进入淘宝前台则提前结束等待并执行

     */

    private fun startBootDelay(app: Application) {

        bootAt = System.currentTimeMillis()

        bootWake = false

        bootDone = false

        Thread({

            record(TAG, "⏳ 宿主环境启动中，等待安全环境就绪...")

            val endAt = System.currentTimeMillis() + 5_000L

            while (System.currentTimeMillis() < endAt) {

                if (bootWake && System.currentTimeMillis() - bootAt >= 2000L) {

                    record(TAG, "⚡ 宿主已回前台，环境就绪")

                    break

                }

                try { Thread.sleep(500) } catch (_: Throwable) {}

            }

            bootDone = true

            try {

                // 启动完成后再写一次证据（时间戳更新，覆盖启动初期可能写失败的场景）
                updateStatus(
                    framework = ModuleStatus.detectFramework(classLoader ?: ClassLoader.getSystemClassLoader()),
                    packageName = "com.taobao.taobao",
                    version = hostVersion.toString(),
                    api = xposedApiVersion(),
                    pid = android.os.Process.myPid(),
                    startElapsedRealtime = android.os.SystemClock.elapsedRealtime(),
                    moduleVersionCode = BuildConfig.VERSION_CODE
                )

                record(TAG, "🛡️ 宿主淘宝运行中，安全监听与SPY已就绪 (冷启动不自动触发任务，防风控黑设备)")

            } catch (e: Throwable) {

                record(TAG, "启动状态更新异常: ${e.message}")

            }

        }, "TaoTaoSign-BootDelay").start()

        startStatusHeartbeat()

    }

    /**
     * 激活证据心跳。
     *
     * 【为什么需要】状态文件之前只在宿主启动时写一次。
     * UI 用 15 分钟时间窗判定有效性，于是淘宝一直开着、模块明明还活着，
     * 过了 15 分钟也会变成「未激活」。
     *
     * 这里在宿主进程存活期间定期刷新时间戳，使证据与真实存活状态同步。
     * 只在模块真正在宿主进程里运行时才会执行到 → 不会伪造激活。
     */
    private fun startStatusHeartbeat() {

        Thread({

            while (true) {

                try {

                    Thread.sleep(HEARTBEAT_INTERVAL_MS)

                    updateStatus(
                        framework = ModuleStatus.detectFramework(classLoader ?: ClassLoader.getSystemClassLoader()),
                        packageName = "com.taobao.taobao",
                        version = hostVersion.toString(),
                        api = xposedApiVersion(),
                        pid = android.os.Process.myPid(),
                        startElapsedRealtime = android.os.SystemClock.elapsedRealtime(),
                        moduleVersionCode = BuildConfig.VERSION_CODE
                    )

                } catch (_: InterruptedException) {

                    return@Thread

                } catch (_: Throwable) {

                    // 单次写失败不影响后续续期

                }

            }

        }, "TaoTaoSign-StatusHeartbeat").apply { isDaemon = true }.start()

    }



    /**

     * 监听宿主前台 Activity (对齐原版 Main.java hookForeground)

     */

    private fun hookForeground(app: Application) {

        try {

            app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {

                override fun onActivityResumed(activity: Activity) {
                    topActivity = java.lang.ref.WeakReference(activity)
                    lastActivityResumedAtMs = android.os.SystemClock.elapsedRealtime()
                    if (!bootDone) {
                        bootWake = true
                    }
                    handleHostActivityResume()
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

                override fun onActivityStarted(activity: Activity) {}

                override fun onActivityPaused(activity: Activity) {
                    lastActivityPausedAtMs = android.os.SystemClock.elapsedRealtime()
                }

                override fun onActivityStopped(activity: Activity) {}

                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

                override fun onActivityDestroyed(activity: Activity) {}

            })

        } catch (e: Throwable) {

            Log.debug(TAG, "registerActivityLifecycleCallbacks: ${e.message}")

        }

    }



    private var lastHostResumeRunTime = 0L



    private fun hookLauncherResume() {

        val resumeHook = object : XC_MethodHook() {

            override fun afterHookedMethod(param: MethodHookParam?) {

                handleHostActivityResume()

            }

        }



        try {

            XposedHelpers.findAndHookMethod(

                HostClasses.LAUNCHER_ACTIVITY,

                classLoader,

                "onResume",

                resumeHook

            )

        } catch (_: Throwable) {}



        try {

            XposedHelpers.findAndHookMethod(

                "com.taobao.tao.TBMainActivity",

                classLoader,

                "onResume",

                resumeHook

            )

        } catch (_: Throwable) {}

    }



    private fun handleHostActivityResume() {

        try {

            if (!init) {

                if (initHandler()) init = true

            }

            val targetUid = HookUtil.getUserId(classLoader ?: appContext?.classLoader ?: javaClass.classLoader) ?: currentUid ?: "default_tb_user"

            UserMap.setCurrentUserId(targetUid)

            // 关键修复：initHandler 只在 init==false 时跑，而启动初期还没登录态，
            // 配置会被锁在 default_tb_user 上。拿到真实 userId 后必须按真实用户重载配置，
            // 否则用户在自己账号里改的开关（如随宿主启动、定时执行点）永远不会生效。
            reloadConfigForUser(targetUid)



            // 随宿主启动自动执行 (需用户主动开启，且必须具备有效 ASAC)
            if (BaseModel.autoTasksEnabled.value && BaseModel.autoRunOnHostStart.value) {
                val asac = AsacManager.latestAsac
                if (asac.isBlank()) {
                    record(TAG, "⏸️ 随宿主自动执行跳过：尚未获取有效 ASAC 凭据，请先在淘宝打开一次活动页面")
                    return
                }
                val now = System.currentTimeMillis()
                // 3分钟冷却时间，避免在应用内频繁切页面时重复触发
                if (now - lastHostResumeRunTime > 3 * 60 * 1000L) {
                    lastHostResumeRunTime = now
                    record(TAG, "📱 检测到宿主淘宝前台运行，将在 5 秒后安全调度任务...")
                    mainHandler?.postDelayed({
                        execute(Runnable {
                            try {
                                if (!BaseModel.autoTasksEnabled.value || !BaseModel.autoRunOnHostStart.value) {
                                    record(TAG, "⏸️ 延迟启动已取消：自动任务或随宿主启动开关已关闭")
                                    return@Runnable
                                }
                                TaskRunnerAdapter().run(true, null)
                            } catch (e: Throwable) {
                                record(TAG, "随宿主启动任务执行异常: ${e.message}")
                            }
                        })
                    }, 5000L)
                }
            }

        } catch (t: Throwable) {

            printStackTrace(TAG, "handleHostActivityResume error", t)

        }

    }



    private fun initVersionInfo(packageName: String?) {

        try {

            val pInfo: PackageInfo = appContext!!.packageManager.getPackageInfo(packageName!!, 0)

            hostVersion = HostVersion(pInfo.versionName.toString())

            record(TAG, "📦 目标应用版本: $hostVersion")

        } catch (_: Exception) {

            hostVersion = HostVersion("")

        }

    }

    /**
     * 读取当前 Xposed 框架的 API 版本。
     * 不同框架（LSPosed / LSPatch / 原版 Xposed）暴露方式不同，取不到就返回 -1，
     * 绝不编造一个“看起来正常”的值。
     */
    private fun xposedApiVersion(): Int {
        return try {
            val cls = Class.forName("de.robv.android.xposed.XposedBridge")
            val f = cls.getDeclaredField("XPOSED_BRIDGE_VERSION")
            f.isAccessible = true
            (f.get(null) as? Number)?.toInt() ?: -1
        } catch (_: Throwable) {
            -1
        }
    }



    private fun loadLibs() {

        try {

            // 【原缺陷】dexkitDestFile 位于外部共享目录，之前只由 UI 进程（MainViewModel）
            // 负责从 nativeLibraryDir 复制过去。若用户没打开过模块 App，这个文件就不存在，
            // 宿主进程只会打印 “SO file not exists” 然后静默跳过。
            // 这里在宿主进程内直接自给：源文件缺失时先尝试从 nativeLibraryDir 补齐。
            if (!dexkitDestFile.exists()) {

                try {

                    AssetUtil.copySoFileToStorage(appContext!!, dexkitDestFile)

                } catch (t: Throwable) {

                    Log.error(TAG, "补充复制 so 失败: ${t.message}")

                }

            }

            loadNativeLibs(appContext!!, dexkitDestFile)

        } catch (t: Throwable) {

            Log.error(TAG, "loadLibs failed: ${t.message}")

        }

    }



    @SuppressLint("UnsafeDynamicallyLoadedCode")

    private fun loadNativeLibs(context: Context, soFile: File) {

        try {

            val finalSoFile = copyStorageSoFileToPrivateDir(context, soFile)

            if (finalSoFile != null && finalSoFile.exists()) {

                System.load(finalSoFile.absolutePath)

            }

        } catch (t: Throwable) {

            Log.error(TAG, "载入so库失败: ${soFile.name} - ${t.message}")

        }

    }



    // --- 广播接收器 ---

    internal class HostBroadcastReceiver : BroadcastReceiver() {

        override fun onReceive(context: Context?, intent: Intent) {

            val action = intent.action ?: return
            @Suppress("DEPRECATION")
            val independentReply = runCatching {
                intent.getParcelableExtra<android.os.ResultReceiver>(com.mangi.taotaosign.util.HostCommandReply.RECEIVER)
            }.getOrNull()
            val replyId = intent.getStringExtra(com.mangi.taotaosign.util.HostCommandReply.REQUEST_ID)
            val diagnosticId = if (action == BroadcastActions.STATUS || action == BroadcastActions.EXECUTE) {
                runCatching { intent.getStringExtra(com.mangi.taotaosign.util.BroadcastDiagnostics.EXTRA_ID) }.getOrNull()
            } else null
            if (action == BroadcastActions.STATUS || action == BroadcastActions.EXECUTE) {
                com.mangi.taotaosign.util.BroadcastDiagnostics.log(if (isOrderedBroadcast) "host_enter_ordered" else "host_enter_unordered", action, diagnosticId)
            }



            if (finalProcessName != null && finalProcessName!!.endsWith(":widgetProvider")) {

                return

            }



            when (action) {

                BroadcastActions.STATUS -> {
                    if (com.mangi.taotaosign.BuildConfig.DEBUG && intent.getBooleanExtra("account_compare_probe", false)) {
                        val loader = classLoader ?: appContext?.classLoader ?: ApplicationHook::class.java.classLoader
                        if (loader != null) AccountProbe.start(loader)
                        return
                    }
                    if (isOrderedBroadcast || independentReply != null) {
                        val uid = HookUtil.getUserId(classLoader ?: appContext?.classLoader ?: ApplicationHook::class.java.classLoader) ?: currentUid
                        val ready = init && !uid.isNullOrBlank() && uid != "default_tb_user"
                        val reason = when {
                            !init -> "Taobao hook is not initialized"
                            uid.isNullOrBlank() || uid == "default_tb_user" -> "Taobao account/session is not ready"
                            else -> "Ready"
                        }
                        val payload = org.json.JSONObject()
                            .put("ready", ready)
                            .put("reason", reason)
                            .put("asacReady", AsacManager.latestAsac.isNotBlank())
                            .put("activeRun", TaskRunState.activeRun().orEmpty())
                            .put("states", org.json.JSONObject(TaskRunState.snapshotJson()))
                            .toString()
                        val statusCode = if (ready) android.app.Activity.RESULT_OK else android.app.Activity.RESULT_CANCELED
                        if (isOrderedBroadcast) {
                            resultCode = statusCode
                            setResultData(payload)
                        }
                        com.mangi.taotaosign.util.BroadcastDiagnostics.log("host_status_result_set", action, diagnosticId, statusCode, true)
                        runCatching { com.mangi.taotaosign.util.HostCommandReply.send(independentReply, replyId, statusCode, payload) }
                            .onFailure { Log.printStackTrace(TAG, "Independent status reply failed", it) }
                    }
                }

                BroadcastActions.EXECUTE, "com.mangi.taotaosign.TRIGGER_ACTION" -> {

                    val targetTask = intent.getStringExtra("task")
                    val scheduledTaskName = intent.getStringExtra("taskName")
                    val isScheduledAlarm = targetTask.isNullOrBlank() && !scheduledTaskName.isNullOrBlank()
                    val maySchedule = com.mangi.taotaosign.task.ManualSchedulePolicy.maySchedule(targetTask)
                    val pendingResult = if (isOrderedBroadcast) goAsync() else null

                    record(TAG, "⚡ [广播触发] 收到外部触发指令 (task=${targetTask ?: "ALL"})...")

                    execute(Runnable {
                        var replyCode = android.app.Activity.RESULT_CANCELED
                        var replyData = "REJECTED:Task did not start"
                        try {
                            if (!init) initHandler()

                            val targetUid = HookUtil.getUserId(classLoader ?: appContext?.classLoader ?: ApplicationHook::class.java.classLoader) ?: currentUid
                            if (targetUid.isNullOrBlank() || targetUid == "default_tb_user") {
                                error("Taobao account/session is not ready")
                            }

                            UserMap.setCurrentUserId(targetUid)
                            reloadConfigForUser(targetUid)

                            val rejection = when {
                                isScheduledAlarm -> {
                                    if (!BaseModel.autoTasksEnabled.value) {
                                        "Automatic task scheduling is disabled"
                                    } else {
                                        TaskRunnerAdapter().requestRun(true, null)
                                    }
                                }
                                targetTask.isNullOrBlank() -> error("Missing task target")
                                targetTask == "ALL" || targetTask == "ALL_TASKS" ->
                                    ManualTask.start(listOf(CustomTask.ALL_TASKS))
                                else -> {
                                    val customTask = try {
                                        CustomTask.valueOf(targetTask)
                                    } catch (_: IllegalArgumentException) {
                                        error("Unknown task: $targetTask")
                                    }
                                    val title = when (customTask) {
                                        CustomTask.D11_SINGLE_GOODS -> "好物沉浸看"
                                        CustomTask.D11_SINGLE_WANDER -> "好物随心逛"
                                        else -> null
                                    }
                                    val activityCategory = when (customTask) {
                                        CustomTask.COIN_SINGLE_SELECTED -> "coin"
                                        CustomTask.FARM_SINGLE_SELECTED -> "farm"
                                        else -> null
                                    }
                                    val bound = if (title != null || customTask == CustomTask.D11_SINGLE_SELECTED || activityCategory != null) {
                                        val loader = classLoader ?: error("淘宝账号状态不可用")
                                        val live = com.mangi.taotaosign.hook.AccountProbe.consistentUser(loader)
                                        if (live == null || live != targetUid) error("账号状态已变化，请重新查询")
                                        val generation = UserMap.accountGeneration
                                        val token = intent.getStringExtra(if (activityCategory == null) "d11_snapshot" else "activity_snapshot").orEmpty()
                                        if (activityCategory != null) {
                                            com.mangi.taotaosign.task.ActivitySnapshotStore.forCategory(activityCategory)?.consumeFlexible(token, live, generation, android.os.SystemClock.elapsedRealtime())
                                                ?: error("任务快照失效或账号变化，请重新查询")
                                        } else if (customTask == CustomTask.D11_SINGLE_SELECTED) {
                                            com.mangi.taotaosign.task.D11SnapshotStore.bindings.consumeFlexible(token, live, generation, android.os.SystemClock.elapsedRealtime())
                                                ?: error("任务快照失效或账号变化，请重新查询")
                                        } else {
                                            val selectedTitle = requireNotNull(title)
                                            val taskId = com.mangi.taotaosign.task.D11SnapshotStore.bindings.consume(token, live, generation, selectedTitle, android.os.SystemClock.elapsedRealtime())
                                                ?: error("任务快照失效或账号变化，请重新查询")
                                            com.mangi.taotaosign.task.D11BoundTask(live, generation, selectedTitle, taskId)
                                        }
                                    } else null
                                    ManualTask.start(listOf(customTask), bound)
                                }
                            }

                            if (rejection == null) {
                                replyCode = android.app.Activity.RESULT_OK
                                val runId = if (isScheduledAlarm) "AUTO:$scheduledTaskName" else targetTask
                                replyData = "STARTED:${runId ?: ""}"
                                record(TAG, "🎯 Task admitted: ${runId ?: ""}")
                            } else {
                                replyData = "REJECTED:$rejection"
                                record(TAG, "⚠️ Task start rejected: $rejection")
                            }

                            if (maySchedule && replyCode == android.app.Activity.RESULT_OK && BaseModel.autoTasksEnabled.value && BaseModel.manualTriggerAutoSchedule.value) {
                                record(TAG, "根据 manualTriggerAutoSchedule 配置，安排下一次轮询执行")
                                scheduleNextExecutionInternal(System.currentTimeMillis())
                            }

                            if (maySchedule && replyCode == android.app.Activity.RESULT_OK && BaseModel.enableSystemAlarmFallback.value) {
                                record(TAG, "🔁 系统闹钟兜底已触发，重建下一轮定时")
                                setWakenAtTimeAlarm()
                            }
                        } catch (t: Throwable) {
                            replyData = "REJECTED:${t.message ?: t.javaClass.simpleName}"
                            record(TAG, "❌ 执行手动触发任务失败: ${t.message}")
                            printStackTrace(TAG, "execute broadcast error", t)
                        } finally {
                            runCatching { com.mangi.taotaosign.util.HostCommandReply.send(independentReply, replyId, replyCode, replyData) }
                                .onFailure { Log.printStackTrace(TAG, "Independent task reply failed", it) }
                            pendingResult?.let { result ->
                                result.setResultCode(replyCode)
                                result.setResultData(replyData)
                                com.mangi.taotaosign.util.BroadcastDiagnostics.log("host_finish_before", action, diagnosticId, replyCode, replyData.isNotEmpty())
                                result.finish()
                                com.mangi.taotaosign.util.BroadcastDiagnostics.log("host_finish_after", action, diagnosticId, replyCode, replyData.isNotEmpty())
                            }
                        }
                    })
                }



                BroadcastActions.RESTART -> execute(Runnable {

                    val targetUserId = intent.getStringExtra("userId")

                    val currentUserId = HookUtil.getUserId(classLoader!!)

                    if (targetUserId != null && targetUserId != currentUserId) {

                        record(TAG, "忽略非当前用户的重启广播: target=$targetUserId, current=$currentUserId")

                        return@Runnable

                    }

                    initHandler()

                })



                BroadcastActions.RE_LOGIN -> {

                    record(TAG, "收到重新登录指令")

                }

                BroadcastActions.RPC_TEST -> handleRpcTest(intent)

            }

        }



        private fun handleRpcTest(intent: Intent) {

            execute({

                record(TAG, "RPC测试: $intent")

                try {

                    val rpc = DebugRpc()

                    rpc.start(

                        intent.getStringExtra("method"),

                        intent.getStringExtra("data"),

                        intent.getStringExtra("type"),
                        { summary ->
                            val receiver = intent.getParcelableExtra<android.os.ResultReceiver>(com.mangi.taotaosign.util.HostCommandReply.RECEIVER)
                            val id = intent.getStringExtra(com.mangi.taotaosign.util.HostCommandReply.REQUEST_ID)
                            com.mangi.taotaosign.util.HostCommandReply.send(receiver, id, android.app.Activity.RESULT_OK, summary)
                        }

                    )

                } catch (_: Throwable) {}

            })

        }

    }



    companion object {

        const val TAG: String = "ApplicationHook"

        /** 激活证据心跳间隔：必须小于 UI 侧的 15 分钟有效期，留足容错。 */
        private const val HEARTBEAT_INTERVAL_MS = 5 * 60 * 1000L

        var finalProcessName: String? = ""



        private var mBroadcastReceiver: HostBroadcastReceiver? = null
        private var pendingCommandReceiver: PendingCommandReceiver? = null



        @JvmField

        var classLoader: ClassLoader? = null



        @JvmField

        @get:JvmStatic

        @Volatile

        var appContext: Context? = null

        @JvmField
        @Volatile
        var topActivity: java.lang.ref.WeakReference<Activity>? = null

        @JvmField
        @Volatile
        var lastActivityPausedAtMs: Long = 0L

        @JvmField
        @Volatile
        var lastActivityResumedAtMs: Long = 0L



        private val taskLock = Any()



        @Volatile

        private var isTaskRunning = false



        @JvmStatic

        var hostVersion: HostVersion = HostVersion("")



        @get:JvmStatic

        @Volatile

        var isHooked: Boolean = false

            private set



        @Volatile

        private var init = false



        @Volatile

        var dayCalendar: Calendar?



        @JvmField

        @Volatile

        var offline: Boolean = false



        @JvmStatic

        fun setOffline(value: Boolean) {

            offline = value

        }



        @SuppressLint("StaticFieldLeak")

        var service: Service? = null



        var mainHandler: Handler? = null

        var mainTask: MainTask? = null



        @Volatile

        var rpcBridge: RpcBridge? = null

        private val rpcBridgeLock = Any()



        private var rpcVersion: RpcVersion? = null



        @Volatile

        var lastExecTime: Long = 0



        @Volatile

        var nextExecutionTime: Long = 0



        init {

            dayCalendar = Calendar.getInstance()

            resetToMidnight(dayCalendar!!)

        }



        private fun runMainTaskLogic() {

            var wakeLockHeld = false

            try {

                if (BaseModel.stayAwake.value && appContext != null) {

                    WakeLockManager.acquire(appContext!!)

                    wakeLockHeld = true

                }

                TaskLock().use { _ ->

                    if (!init || !Config.isLoaded()) {

                        initHandler()

                    }

                    val currentTime = System.currentTimeMillis()

                    if (currentTime - lastExecTime < 2000) {

                        record(TAG, "⚠️ 间隔过短，跳过")

                        return

                    }



                    val targetUid = HookUtil.getUserId(classLoader ?: appContext?.classLoader ?: ApplicationHook::class.java.classLoader) ?: currentUid ?: "default_tb_user"

                    UserMap.setCurrentUserId(targetUid)

                    // 定时/广播入口同样要保证配置属于当前真实用户

                    reloadConfigForUser(targetUid)



                    lastExecTime = currentTime

                    record(TAG, "🚀 开始执行任务 (UID: $targetUid)")

                    TaskRunnerAdapter().run()

                }

            } catch (e: IllegalStateException) {

                record(TAG, "⚠️ " + e.message)

            } catch (e: Exception) {

                Log.printStackTrace(TAG, e)

                val waitMin = BaseModel.waitWhenException.value

                if (waitMin > 0) {

                    record(TAG, "⚠️ 任务执行发生异常，根据 waitWhenException 配置，将在 $waitMin 分钟后重试")

                    scheduleUnified(waitMin * 60 * 1000L, "异常等待重试") {

                        execHandler()

                    }

                }

            } finally {

                if (wakeLockHeld) {

                    WakeLockManager.release()

                }

            }

        }



        private fun ensureScheduler() {

            if (appContext != null) {

                SmartSchedulerManager.initialize(appContext!!)

            }

        }







        /**
         * 按真实 userId 重载配置（关键修复）。
         *
         * 背景：宿主冷启动时 HookUtil 还拿不到登录态，initHandler() 会先按
         * default_tb_user 把配置加载完并置 init=true。之后即使拿到真实 userId，
         * 因为 init 已为 true，initHandler() 再也不会重跑，配置就永久卡在默认用户上：
         * 用户在真实账号里改的 autoRunOnHostStart / 定时执行点 全部不生效。
         *
         * 这里在拿到真实 userId 后做一次幂等的“切用户重载”，并重建定时闹钟。
         */
        @Synchronized
        private fun reloadConfigForUser(userId: String?) {

            val target = if (userId.isNullOrBlank()) "default_tb_user" else userId

            if (Config.isLoadedFor(target)) return

            try {

                record(TAG, "🔄 登录态已就绪，按用户 $target 重载配置（当前: ${Config.getLoadedUserId() ?: "未加载"}）")

                Config.load(target)

                CaptureSession.sync(debugMode.value)

                if (!Config.isLoaded()) return

                // 配置变了，定时点/开关都要重建，否则用的还是默认用户那份

                setWakenAtTimeAlarm()

            } catch (t: Throwable) {

                printStackTrace(TAG, "reloadConfigForUser error", t)

            }

        }



        fun scheduleUnified(delayMillis: Long, taskName: String, block: () -> Unit) {

            ensureScheduler()

            val finalDelay = if (delayMillis < 0) 0L else delayMillis

            // 默认走程序计时（协程 + WakeLock），不注册任何系统闹钟。
            //
            // 只有同时满足下面两个条件才会用 AlarmManager：
            //   1) 用户在设置里显式把「定时任务模式」改成系统闹钟；
            //   2) 用户显式打开「兜底：启用系统闹钟」开关。
            //
            // 默认关闭的原因：国产 ROM（MIUI 等）会在熄屏/切后台时批量清理第三方闹钟，
            // 实测闹钟设下去十几秒就被 alarm_cancelled 清掉，既不准时又误导排查。
            val useSystemAlarm = BaseModel.enableSystemAlarmFallback.value &&
                BaseModel.timedTaskModel.value == BaseModel.TimedTaskModel.SYSTEM &&
                appContext != null

            if (useSystemAlarm) {

                try {

                    val am = appContext!!.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

                    if (am != null) {

                        val intent = Intent(BroadcastActions.EXECUTE).apply {

                            setPackage(appContext!!.packageName)

                            putExtra("taskName", taskName)

                        }

                        val pi = PendingIntent.getBroadcast(

                            appContext,

                            taskName.hashCode(),

                            intent,

                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

                        )

                        val triggerAtMillis = System.currentTimeMillis() + finalDelay
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                if (am.canScheduleExactAlarms()) {
                                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                                } else {
                                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                                }
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                            } else {
                                am.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                            }
                        } catch (_: SecurityException) {
                            // 缺少系统精确闹钟权限，优雅降级为非精确空闲唤醒，彻底消除45次警告
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                            } else {
                                am.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                            }
                        }
                        record(TAG, "🤖 [系统计时] 已通过底层 AlarmManager 设置定时唤醒: [$taskName], 延迟: ${finalDelay / 1000}s")
                        return

                    }

                } catch (e: Throwable) {

                    record(TAG, "⚠️ 系统闹钟设置异常，回退程序协程计时: ${e.message}")

                }

            }

            // 📦 程序计时 (SmartSchedulerManager 协程 + WakeLock) —— 默认路径，不使用闹钟

            schedule(finalDelay, taskName, block)

        }



        // Legacy interval scheduling has been retired.
        fun scheduleNextExecutionInternal(lastTime: Long) = Unit

        private fun applyLanguageAndLocale() {
            if (!BaseModel.languageSimplifiedChinese.value) return
            try {
                val locale = Locale.SIMPLIFIED_CHINESE
                Locale.setDefault(locale)
                TimeZone.setDefault(TimeZone.getTimeZone("GMT+8"))
                appContext?.resources?.configuration?.setLocale(locale)
            } catch (_: Throwable) {}
        }

        @Synchronized
        private fun initHandler(): Boolean {

            applyLanguageAndLocale()

            try {
                if (init) destroyHandler()



                if (appContext == null) return false



                try {

                    registerBroadcastReceiver(appContext!!)

                } catch (_: Throwable) {}



                ensureScheduler()

                Model.initAllModel()



                val userId = HookUtil.getUserId(classLoader ?: appContext?.classLoader ?: ApplicationHook::class.java.classLoader) ?: "default_tb_user"

                UserMap.setCurrentUserId(userId)



                record(TAG, "桃桃签 开始初始化配置 (UID: $userId)...")



                Config.load(userId)

                CaptureSession.sync(debugMode.value)

                if (!Config.isLoaded()) return false



                Notify.init(appContext!!)

                setWakenAtTimeAlarm()







                synchronized(rpcBridgeLock) {

                    rpcBridge = MtopBridge()

                    rpcBridge!!.load()

                    rpcVersion = rpcBridge!!.getVersion()

                }



                if (newRpc.value && debugMode.value) {

                    HookUtil.hookRpcBridgeExtension(classLoader!!, sendHookData.value, sendHookDataUrl.value)

                    HookUtil.hookDefaultBridgeCallback(classLoader!!)

                }



                Model.bootAllModel(classLoader)

                load(userId)

                updateDay()


                val successMsg = "桃桃签已加载"

                record(successMsg)

                show(successMsg)



                offline = false

                init = true

                return true

            } catch (th: Throwable) {

                printStackTrace(TAG, "startHandler", th)

                return false

            }

        }



        @Synchronized

        fun destroyHandler() {

            try {

                shutdownAndRestart()



                if (appContext != null) {

                    stopHandler()

                    destroyData()

                    Status.unload()

                    stop()

                    clearIntervalLimit()

                    Config.unload()

                    UserMap.unload()

                }



                cleanup()

                unregisterBroadcastReceiver(appContext)



                synchronized(rpcBridgeLock) {

                    if (rpcBridge != null) {

                        rpcVersion = null

                        rpcBridge!!.unload()

                        rpcBridge = null

                    }

                    stopAllTask()

                }

            } catch (th: Throwable) {

                printStackTrace(TAG, "stopHandler err:", th)

            }

        }



        fun execHandler() {

            if (!BaseModel.autoTasksEnabled.value) {
                record(TAG, "Automatic task run ignored: global automatic-task switch is off")
                return
            }

            runMainTaskLogic()

        }



        private fun stopHandler() {

            if (mainTask != null) mainTask!!.stopTask()

            stopAllTask()

        }



        fun updateDay() {

            val now = Calendar.getInstance()

            if (dayCalendar == null || dayCalendar!!.get(Calendar.DAY_OF_MONTH) != now.get(Calendar.DAY_OF_MONTH)) {

                dayCalendar = now.clone() as Calendar

                resetToMidnight(dayCalendar!!)

                record(TAG, "日期更新")

                setWakenAtTimeAlarm()

            }

            try {

                save(now)

            } catch (_: Exception) {}

        }



        private fun resetToMidnight(calendar: Calendar) {

            calendar.set(Calendar.HOUR_OF_DAY, 0)

            calendar.set(Calendar.MINUTE, 0)

            calendar.set(Calendar.SECOND, 0)

            calendar.set(Calendar.MILLISECOND, 0)

        }



        fun sendBroadcast(action: String?) {

            if (appContext != null) appContext!!.sendBroadcast(Intent(action))

        }



        fun sendBroadcastShell(api: String?, message: String?) {

            if (appContext == null) return

            val intent = Intent("com.mangi.taotaosign.SHELL")

            intent.putExtra(api, message)

            appContext!!.sendBroadcast(intent, null)

        }



        @JvmStatic

        fun reLoginByBroadcast() {

            sendBroadcast(BroadcastActions.RE_LOGIN)

        }



        fun restartByBroadcast() {

            sendBroadcast(BroadcastActions.RESTART)

        }



        fun reOpenApp() {

            record(TAG, "已禁用自动拉起宿主Activity")

        }



        // Legacy fixed-time and wake-up schedules have been retired.
        private fun setWakenAtTimeAlarm() = Unit


        fun registerBroadcastReceiver(context: Context) {

            if (mBroadcastReceiver != null) return



            try {

                mBroadcastReceiver = HostBroadcastReceiver()

                val filter = IntentFilter()

                filter.addAction(BroadcastActions.RESTART)

                filter.addAction(BroadcastActions.RE_LOGIN)

                filter.addAction(BroadcastActions.STATUS)

                filter.addAction(BroadcastActions.RPC_TEST)

                filter.addAction(BroadcastActions.EXECUTE)

                filter.addAction("com.mangi.taotaosign.TRIGGER_ACTION")



                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {

                    context.registerReceiver(mBroadcastReceiver, filter, Context.RECEIVER_EXPORTED)

                } else {

                    context.registerReceiver(mBroadcastReceiver, filter)

                }

                record(TAG, "BroadcastReceiver registered (含EXECUTE触发指令)")

                // The host may be unable to see the module's permission metadata. Android still
                // enforces this signature permission on the sender when delivering broadcasts.
                try {
                    val permission = com.mangi.taotaosign.util.PendingCommand.PERMISSION
                    val metadata = try {
                        @Suppress("DEPRECATION")
                        val info = context.packageManager.getPermissionInfo(permission, 0)
                        @Suppress("DEPRECATION")
                        PendingPermissionPolicy.Metadata(info.packageName,
                            (info.protectionLevel and android.content.pm.PermissionInfo.PROTECTION_MASK_BASE) == android.content.pm.PermissionInfo.PROTECTION_SIGNATURE)
                    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                        null
                    }
                    if (!PendingPermissionPolicy.allowRegistration(metadata)) {
                        error("Pending management permission is not owned by module")
                    }
                    val receiver = PendingCommandReceiver()
                    val pendingFilter = IntentFilter(com.mangi.taotaosign.util.PendingCommand.ACTION)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        context.registerReceiver(receiver, pendingFilter, permission, null, Context.RECEIVER_EXPORTED)
                    } else {
                        context.registerReceiver(receiver, pendingFilter, permission, null)
                    }
                    pendingCommandReceiver = receiver
                } catch (t: Throwable) {
                    record(TAG, "待核实管理通道未启用：${t.javaClass.simpleName}")
                }

            } catch (th: Throwable) {

                mBroadcastReceiver = null

                printStackTrace(TAG, "Register Receiver failed", th)

            }

        }



        fun unregisterBroadcastReceiver(context: Context?) {

            if (mBroadcastReceiver == null || context == null) return

            pendingCommandReceiver?.let { runCatching { context.unregisterReceiver(it) } }
            pendingCommandReceiver = null

            try {

                context.unregisterReceiver(mBroadcastReceiver)

                record(TAG, "BroadcastReceiver unregistered")

            } catch (_: Throwable) {} finally {

                mBroadcastReceiver = null

            }

        }

    }

}
