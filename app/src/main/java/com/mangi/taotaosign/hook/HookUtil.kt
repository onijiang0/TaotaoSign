package com.mangi.taotaosign.hook

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import com.mangi.taotaosign.data.General
import com.mangi.taotaosign.model.BaseModel.Companion.debugMode
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.maps.UserMap
import org.json.JSONObject
import android.os.SystemClock

object HookUtil {
    private const val TAG = "HookUtil"

    private val pendingRpc = AriverPendingRequests(256, 120_000L)
    private var rpcHookInstalled = false
    private var callbackHookInstalled = false

    /**
     * Hook RpcBridgeExtension.rpc 方法，记录请求信息
     * （淘宝内部同样使用 ARiver 框架，该类在淘宝中同样存在）
     */
    @Synchronized fun hookRpcBridgeExtension(classLoader: ClassLoader, isdebug: Boolean, debugUrl: String) {
        if (rpcHookInstalled) return
        val className = "com.alibaba.ariver.commonability.network.rpc.RpcBridgeExtension"
        var stage = "加载 JSON 类型"
        try {
            val jsonClassName = General.JSON_OBJECT_NAME

            val jsonClass = Class.forName(jsonClassName, false, classLoader)
            stage = "加载 App 类型"
            val appClass = XposedHelpers.findClass("com.alibaba.ariver.app.api.App", classLoader)
            stage = "加载 Page 类型"
            val pageClass = XposedHelpers.findClass("com.alibaba.ariver.app.api.Page", classLoader)
            stage = "加载 ApiContext 类型"
            val apiContextClass = XposedHelpers.findClass("com.alibaba.ariver.engine.api.bridge.model.ApiContext", classLoader)
            stage = "加载 BridgeCallback 类型"
            val bridgeCallbackClass = XposedHelpers.findClass("com.alibaba.ariver.engine.api.bridge.extension.BridgeCallback", classLoader)

            stage = "查找并挂载 rpc 方法"
            XposedHelpers.findAndHookMethod(
                className,
                classLoader,
                "rpc",
                String::class.java,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                String::class.java,
                jsonClass,
                String::class.java,
                jsonClass,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                String::class.java,
                appClass,
                pageClass,
                apiContextClass,
                bridgeCallbackClass,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!debugMode.value) return
                        val args = param.args
                        if (args.size > 15) {
                            val methodName = args[0] as? String ?: return
                            val rawParams = args[4]
                            if (rawParams != null) {
                                Log.capture("RPC请求: $methodName -> ${CapturePrivacy.sanitize(rawParams.toString())}")
                            }

                            val callback = args[15]
                            if (callback == null) return
                            pendingRpc.register(callback, AriverPendingRequests.Request(
                                System.currentTimeMillis(), methodName,
                                CapturePrivacy.sanitize(rawParams?.toString() ?: "null"), isdebug, debugUrl
                            ), SystemClock.elapsedRealtime())
                        }
                    }

                })
            rpcHookInstalled = true
            Log.record(TAG, "Hook RpcBridgeExtension#rpc 成功")
        } catch (t: Throwable) {
            Log.error(TAG, "ARiver 请求侧挂载失败；阶段=$stage；异常=${t.javaClass.name}")
            if (stage == "查找并挂载 rpc 方法") {
                try {
                    val methods = Class.forName(className, false, classLoader).declaredMethods
                        .filter { it.name == "rpc" }.take(8)
                    if (methods.isEmpty()) {
                        Log.record(TAG, "ARiver 请求侧：未找到名为 rpc 的声明方法")
                    } else {
                        methods.forEach { method ->
                            val types = method.parameterTypes.joinToString(",") { it.name }
                            Log.record(TAG, "ARiver 请求侧候选签名：rpc($types)")
                        }
                    }
                } catch (signatureError: Throwable) {
                    Log.record(TAG, "ARiver 候选签名读取失败；异常=${signatureError.javaClass.name}")
                }
            }
            Log.printStackTrace(TAG, "Hook RpcBridgeExtension#rpc 失败", t)
        }
    }

    /**
     * Hook DefaultBridgeCallback.sendJSONResponse 方法，记录响应内容
     */
    @Synchronized fun hookDefaultBridgeCallback(classLoader: ClassLoader) {
        if (callbackHookInstalled) return
        try {
            val className = "com.alibaba.ariver.engine.common.bridge.internal.DefaultBridgeCallback"
            val jsonClassName = General.JSON_OBJECT_NAME
            val jsonClass = Class.forName(jsonClassName, false, classLoader)
            XposedHelpers.findAndHookMethod(className, classLoader, "sendJSONResponse", jsonClass, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val callback = param.thisObject
                    val request = pendingRpc.take(callback, SystemClock.elapsedRealtime()) ?: return
                    if (!debugMode.value || param.args.isEmpty()) return
                    try {
                        val data = CapturePrivacy.sanitize(param.args[0]?.toString() ?: "null")
                        val res = JSONObject().apply {
                            put("TimeStamp", request.timestamp)
                            put("Method", request.method)
                            put("Params", request.params)
                            put("Data", data)
                        }
                        if (request.forward) HookSender.sendHookData(res, request.url)
                        Log.capture("RPC响应: ${request.method} -> $data")
                    } catch (e: Exception) {
                        Log.record(TAG, "RPC 响应记录失败: ${e.javaClass.simpleName}")
                    }
                }
            })
            callbackHookInstalled = true
            Log.record(TAG, "Hook DefaultBridgeCallback#sendJSONResponse 成功")
        } catch (t: Throwable) {
            Log.printStackTrace(TAG, "Hook DefaultBridgeCallback#sendJSONResponse 失败", t)
        }
    }

    // ================== 淘宝用户信息 ==================

    /**
     * 获取当前登录淘宝用户的 userId
     * 多候选反射：不同版本淘宝 userId 位置不同，逐个尝试
     */
    fun getUserId(classLoader: ClassLoader): String? {
        getCachedUserId()?.let { return it }

        val candidates: List<Pair<String, String>> = listOf(
            // mtop 网关的账号对象
            "mtopsdk.mtop.global.MtopConfig" to "userId",
            "anetwork.channel.util.Utils" to "userId",
            // 淘宝登录账号管理
            "com.taobao.android.login4mtop.KeepTokenLogin" to "userId",
            "com.taobao.tao.remotebusiness.LoginHelper" to "userId",
            // 老版本全局信息
            "com.taobao.common.security.UserTrack" to "userId"
        )
        for ((cls, field) in candidates) {
            try {
                val c = XposedHelpers.findClass(cls, classLoader)
                val f = c.getDeclaredField(field)
                f.isAccessible = true
                val v = f.get(null)
                if (v is String && v.isNotBlank()) {
                    cacheUserId(v)
                    return v
                }
            } catch (_: Throwable) {
                // try next
            }
        }

        // 反射静态方法尝试
        val methodCandidates: List<Pair<String, String>> = listOf(
            "com.taobao.login4android.Login" to "getUserId",
            "com.taobao.login4android.api.Login" to "getUserId",
            "com.taobao.tao.util.TBDeviceInfo" to "getUserId",
            "com.taobao.android.util.UserInfo" to "getUserId",
            "mtopsdk.mtop.util.MtopUtils" to "getUserId"
        )
        for ((cls, mtd) in methodCandidates) {
            try {
                val c = XposedHelpers.findClass(cls, classLoader)
                val m = c.getDeclaredMethod(mtd)
                m.isAccessible = true
                val v = m.invoke(null)
                if (v is String && v.isNotBlank()) {
                    cacheUserId(v)
                    return v
                }
            } catch (_: Throwable) {
                // try next
            }
        }
        return null
    }

    @Volatile
    private var cachedUserId: String? = null

    private fun cacheUserId(uid: String) {
        if (cachedUserId != uid) {
            cachedUserId = uid
            UserMap.setCurrentUserId(uid)
            Log.record(TAG, "检测到淘宝用户: $uid")
            try {
                val userEntity = com.mangi.taotaosign.entity.UserEntity(uid, uid, 1, "淘宝用户: $uid", "淘宝用户: $uid", "淘宝用户: $uid")
                UserMap.saveSelf(userEntity)
                com.mangi.taotaosign.util.DataStore.put("activedUser", userEntity)
            } catch (_: Throwable) {}
        }
    }

    private fun getCachedUserId(): String? = cachedUserId
}
