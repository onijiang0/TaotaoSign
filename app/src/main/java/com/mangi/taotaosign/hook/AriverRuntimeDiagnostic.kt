package com.mangi.taotaosign.hook

import android.os.Handler
import android.os.Looper
import com.mangi.taotaosign.util.Log
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Temporary, opt-in observation; never reads payloads or changes a call. */
internal object AriverRuntimeDiagnostic {
    private const val TAG = "ARiver-DIAG"
    private const val MARKER = "/sdcard/Android/media/com.taobao.taobao/TaotaoSign/ariver-diagnostic.once"
    private val hooks = mutableListOf<XC_MethodHook.Unhook>()
    private val installed = mutableSetOf<Class<*>>()
    private val callbackMethods = mutableSetOf<java.lang.reflect.Method>()
    private val callbacks = java.util.IdentityHashMap<Any, Boolean>()
    private val pageApis = mutableMapOf<Int, String>()
    private var treeExecutor: ThreadPoolExecutor? = null
    private var stackCapture: MtopStackCapture? = null
    private var bridgeCorrelation: BridgeCorrelation? = null
    private var callbackStacks: CallbackStackCapture? = null
    @Volatile private var responseCounters: ResponseCaptureCounters? = null
    @Volatile private var identityCorrelation: ResponseIdentityCorrelation? = null
    @Volatile private var active = false
    fun isSchemaOnlyActive(): Boolean = active

    private fun identity(value: Any?): String = if (value == null) "null" else
        "${value.javaClass.name}@${System.identityHashCode(value).toString(16)}"

    @Synchronized fun start(loader: ClassLoader) {
        if (active || !File(MARKER).isFile) return
        active = true
        treeExecutor = ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, ArrayBlockingQueue(8), { task ->
            Thread(task, "SignTreeDiagnostic").apply { isDaemon = true }
        })
        responseCounters = ResponseCaptureCounters()
        identityCorrelation = ResponseIdentityCorrelation(2048)
        Handler(Looper.getMainLooper()).postDelayed({ reportResponseCounters() }, 60_000L)
        stackCapture = MtopStackCapture(200)
        bridgeCorrelation = BridgeCorrelation(500)
        callbackStacks = CallbackStackCapture(5)
        observeMtopRequests(loader)
        observeJsBridge(loader)
        Log.record(TAG, "开始限时观察；宿主加载器=${identity(loader)}")
        Thread({
            repeat(60) {
                synchronized(this) { if (!active) return@Thread }
                AriverDiagnosticTargets.classes.forEach { name ->
                    try { observe(Class.forName(name, false, loader)) }
                    catch (_: ClassNotFoundException) { }
                    catch (t: Throwable) { Log.record(TAG, "查找失败: $name 异常=${t.javaClass.name}") }
                }
                try { Thread.sleep(5_000L) } catch (_: InterruptedException) { return@Thread }
            }
        }, "AriverDiagnostic").start()
        Handler(Looper.getMainLooper()).postDelayed({ stop() }, 300_000L)
    }

    fun countResponse(stage: ResponseCaptureCounters.Stage) {
        try { responseCounters?.increment(stage) } catch (_: Throwable) { }
    }

    private fun reportResponseCounters() {
        val snapshot = responseCounters?.snapshot() ?: return
        Log.record("RESPONSE-DIAG", snapshot.entries.joinToString(" ") { "${it.key}=${it.value}" })
        identityCorrelation?.summary()?.let { Log.record("IDENTITY-DIAG", "bridgeObjects=${it.bridgeObjects} matched=${it.matched} nullBridge=${it.nullBridge} overflow=${it.overflow}") }
    }

    fun correlateProxyResponse(response: Any?) {
        try { identityCorrelation?.proxy(response) } catch (_: Throwable) { }
    }

    @Synchronized private fun observeJsBridge(loader: ClassLoader) {
        try {
            val name = "com.taobao.tao.remotebusiness.js.MtopJSBridge\$MtopJSListener"
            val type = Class.forName(name, false, loader)
            type.declaredConstructors.filter { ctor ->
                ctor.parameterTypes.size == 3 &&
                    ctor.parameterTypes[0].name == "com.taobao.tao.remotebusiness.MtopBusiness" &&
                    ctor.parameterTypes[1].name == "com.taobao.tao.remotebusiness.IRemoteBaseListener"
            }.forEach { ctor ->
                hooks.add(XposedBridge.hookMethod(ctor, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try { recordJsRequest(param.thisObject, param.args[0]) } catch (_: Throwable) { }
                    }
                }))
                Log.record(TAG, "JS 请求关联观察已挂载 $name 构造器")
            }
            type.declaredMethods.filter { it.name in setOf("onSuccess", "onError", "onSystemError", "onTimeOut") }
                .forEach { method ->
                    hooks.add(XposedBridge.hookMethod(method, object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            try { recordJsResponse(param.thisObject, method.name, param.args.getOrNull(1)) } catch (_: Throwable) { }
                        }
                    }))
                    Log.record(TAG, "JS 响应关联观察已挂载 $name#${method.name}")
                }
        } catch (t: Throwable) {
            Log.record(TAG, "JS 关联观察挂载失败: ${t.javaClass.name}")
        }
    }

    @Synchronized private fun recordJsRequest(listener: Any, business: Any) {
        if (!active) return
        val request = XposedHelpers.getObjectField(business, "request") ?: return
        val api = XposedHelpers.callMethod(request, "getApiName") as? String ?: return
        if (!PageCapturePolicy.accepts(api)) return
        val id = bridgeCorrelation?.begin(listener) ?: run {
            Log.record("SIGN-TREE", "JS 关联达到上限或重复，样本可能不完整")
            return
        }
        pageApis[id] = api
        Log.record("JSBRIDGE-DIAG", "请求 id=$id api=$api")
    }

    @Synchronized private fun recordJsResponse(listener: Any, method: String, response: Any?) {
        if (!active) return
        val id = bridgeCorrelation?.finish(listener) ?: return
        val api = pageApis.remove(id)
        identityCorrelation?.bridge(response)
        Log.record("JSBRIDGE-DIAG", "回调 id=$id 方法=$method")
        if (api != null && response != null) captureResponse(api, response, "js:$method:$id")
        callbackStacks?.capture(id, method, Thread.currentThread().stackTrace)?.let {
            Log.record("JS-CALLBACK-STACK", "id=$id $it")
        }
    }

    /** Limited to the opt-in window; observes copies and never alters the response. */
    fun captureResponse(api: String, response: Any, source: String) {
        if (!active || !PageCapturePolicy.accepts(api)) return
            try {
                val bytes = XposedHelpers.callMethod(response, "getBytedata") as? ByteArray
                if (bytes != null && bytes.size <= 64_000) {
                    val copy = bytes.copyOf()
                    try {
                        treeExecutor?.execute {
                            try {
                                val body = String(copy, Charsets.UTF_8)
                                val tree = ResponseFieldTree.describe(body)
                                Log.record("SIGN-TREE", "BEGIN source=$source api=$api bytes=${copy.size}")
                                tree.lines().forEach { Log.record("SIGN-TREE", "source=$source $it") }
                                Log.record("SIGN-TREE", "END source=$source api=$api")
                                if (api.equals("mtop.taobao.ia.foundation.homepage", ignoreCase = true)) {
                                    val states = SignCalendarValues.describe(body)
                                    if (states.isNotEmpty()) states.lines().forEach { Log.record("SIGN-STATE", it) }
                                }
                            } catch (t: Throwable) { Log.record("SIGN-TREE", "source=$source 提取失败=${t.javaClass.simpleName}") }
                        }
                    } catch (_: java.util.concurrent.RejectedExecutionException) {
                        Log.record("SIGN-TREE", "source=$source api=$api 队列已满，字段树不完整")
                    }
                } else Log.record("SIGN-TREE", "source=$source api=$api 响应字节为空或超过64000，未生成字段树")
            } catch (t: Throwable) {
                Log.record("SIGN-TREE", "source=$source api=$api 提取失败=${t.javaClass.simpleName}")
            }
    }

    @Synchronized private fun observeMtopRequests(loader: ClassLoader) {
        try {
            val type = Class.forName("mtopsdk.mtop.intf.MtopBuilder", false, loader)
            type.declaredMethods.filter { it.name == "asyncRequest" || it.name == "syncRequest" }
                .forEach { method ->
                    hooks.add(XposedBridge.hookMethod(method, object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            try { recordMtopStack() } catch (_: Throwable) { }
                        }
                    }))
                    Log.record(TAG, "底层请求观察已挂载 ${type.name}#${method.name}")
                }
        } catch (t: Throwable) {
            Log.record(TAG, "底层请求观察挂载失败: ${t.javaClass.name}")
        }
    }

    @Synchronized private fun recordMtopStack() {
        val capture = stackCapture ?: return
        if (!active) return
        val stack = MtopStackCapture.format(Thread.currentThread().stackTrace, 50)
        if (capture.accept(stack)) Log.record("ARiver-STACK", stack)
    }

    @Synchronized private fun observe(type: Class<*>) {
        if (!active || !installed.add(type)) return
        Log.record(TAG, "发现类 ${type.name} 加载器=${identity(type.classLoader)}")
        try {
            type.declaredMethods.forEach { method ->
                val index = AriverDiagnosticTargets.callbackIndex(type.name, method.name, method.parameterTypes.size)
                    ?: return@forEach
                if (method.parameterTypes[index].name != "com.alibaba.ariver.engine.api.bridge.extension.BridgeCallback") return@forEach
                hooks.add(XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            val callback = param.args.getOrNull(index)
                            Log.record(TAG, "方法命中 ${type.name}#${method.name} 回调=${identity(callback)}")
                            if (callback != null) observeCallback(callback)
                        } catch (_: Throwable) { }
                    }
                }))
                Log.record(TAG, "观察已挂载 ${type.name}#${method.name}")
            }
        } catch (t: Throwable) {
            Log.record(TAG, "观察挂载失败 ${type.name} 异常=${t.javaClass.name}")
        }
    }

    @Synchronized private fun observeCallback(callback: Any) {
        if (!active || callbacks.size >= 128) return
        callbacks[callback] = true
        callback.javaClass.methods.filter {
            it.name == "sendJSONResponse" || it.name == "sendBridgeResponse"
        }.forEach { method ->
            if (!callbackMethods.add(method)) return@forEach
            try {
                hooks.add(XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try { callbackHit(param.thisObject, method.name) } catch (_: Throwable) { }
                    }
                }))
            } catch (t: Throwable) {
                Log.record(TAG, "回调观察挂载失败: ${t.javaClass.name}")
            }
        }
    }

    @Synchronized private fun callbackHit(callback: Any, method: String) {
        if (active && callbacks.remove(callback) != null) {
            Log.record(TAG, "回调命中 $method 回调=${identity(callback)}")
        }
    }

    @Synchronized private fun stop() {
        active = false
        treeExecutor?.shutdownNow()
        treeExecutor = null
        reportResponseCounters()
        responseCounters = null
        identityCorrelation = null
        stackCapture = null
        bridgeCorrelation = null
        callbackStacks = null
        AriverDiagnosticTargets.classes.filter { name -> installed.none { it.name == name } }
            .forEach { Log.record(TAG, "观察结束前宿主加载器未找到: $it") }
        hooks.forEach { try { it.unhook() } catch (_: Throwable) { } }
        hooks.clear()
        installed.clear()
        callbacks.clear()
        pageApis.clear()
        callbackMethods.clear()
        Log.record(TAG, "限时观察结束")
    }
}
