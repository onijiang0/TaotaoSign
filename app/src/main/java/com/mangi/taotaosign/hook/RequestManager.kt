package com.mangi.taotaosign.hook

import android.Manifest
import androidx.annotation.RequiresPermission
import com.mangi.taotaosign.entity.RpcEntity
import com.mangi.taotaosign.hook.rpc.bridge.RpcBridge
import com.mangi.taotaosign.model.BaseModel
import com.mangi.taotaosign.util.CoroutineUtils
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.NetworkUtils
import com.mangi.taotaosign.util.Notify
import com.mangi.taotaosign.util.TimeUtil
import com.mangi.taotaosign.task.CoroutineTaskRunner
import kotlinx.coroutines.CancellationException

/**
 * RPC / Mtop 请求管理器 (带熔断与自愈机制)
 */
object RequestManager {

    private const val TAG = "RequestManager"

    // 连续失败计数器
    private val circuit = RequestFailureCircuit()
    private val lastRetCode = ThreadLocal<String?>()

    @JvmStatic
    fun isCircuitOpen(): Boolean = !circuit.allow()

    @JvmStatic
    fun isNetworkPaused(): Boolean = circuit.isNetworkPaused()

    @JvmStatic
    fun lastResponseRetCode(): String? = lastRetCode.get()

    /** 仅当请求在客户端侧明确未发出（非超时）时返回 true，可用于安全回滚新建的待核实标记。 */
    @JvmStatic
    fun wasLastRequestUnsentNetworkError(): Boolean = isUnsentClientNetworkRetCode(lastRetCode.get())

    internal fun isUnsentClientNetworkRetCode(code: String?): Boolean {
        return code == "ANDROID_SYS_NETWORK_ERROR" ||
            code == "ANDROID_SYS_NO_NETWORK" ||
            code == "FAIL_SYS_NO_NETWORK"
    }

    fun resetOffline() {
        ApplicationHook.offline = false
        circuit.reset()
    }

    /**
     * 核心执行函数 (内联优化)
     * 流程：离线检查 -> 获取 Bridge -> 执行请求 -> 结果校验 -> 错误计数/重置
     */
    private inline fun executeRpc(entity: RpcEntity, block: (RpcBridge) -> String?): String {
        lastRetCode.set(null)
        if (isCircuitOpen()) return ""
        // 1. 【前置检查】offline 表示上游要求暂停写请求，这里拦截一次并计一次失败，
        //    但不再无条件重置——否则熔断状态会被任何一次请求立刻抹掉，等于熔断不存在。
        val methodLog = entity.requestMethod
        entity.responseRetCode = null
        if (ApplicationHook.offline) {
            Log.debug(TAG, "offline 状态，拦截请求: $methodLog")
            handleFailure(methodLog ?: "offline", "offline 状态拦截")
            return ""
        }

        // 2. 获取 Bridge (包含网络检查)
        val bridge = getRpcBridge()
        if (bridge == null) {
            handleFailure("Network/Bridge Unavailable", "网络或Bridge不可用")
            return ""
        }

        if (isCircuitOpen()) return ""

        // 3. 执行请求（标记为自动任务流量，避免混入纯手动抓包日志）
        val result = try {
            AutomatedTrafficGuard.runAutomated(methodLog) { block(bridge) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.printStackTrace(TAG, "RPC 执行异常: $methodLog", e)
            null
        }

        // 4. 结果校验与状态维护
        //    mtop 失败时仍会返回非空 body（ret 里是 FAIL_*），旧逻辑只看"是否为空"，
        //    导致失败被当成成功 → errorCount 永远归零 → 熔断实际失效。
        if (result.isNullOrBlank() || isMtopFailure(result)) {
            val code = entity.responseRetCode?.takeIf { it.isNotBlank() } ?: extractRetCode(result)
            lastRetCode.set(code)
            if (result.isNullOrBlank() || isNetworkRetCode(code)) {
                // 空响应或网络错误不提供业务结果，单独记录；客户端侧断网累计 3 次即暂停本轮。
                handleNetworkFailure(methodLog ?: "Unknown", "retCode=$code", isUnsentClientNetworkRetCode(code))
            } else {
                handleFailure(methodLog ?: "Unknown", "ret=FAIL")
            }
            return result ?: ""
        }
        lastRetCode.set(entity.responseRetCode?.takeIf { it.isNotBlank() } ?: extractRetCode(result))
        circuit.success()
        return result
    }

    /** mtop 网关返回 ret=["FAIL_..."] 时判定为失败（业务层错误码由调用方自行解析） */
    private fun isMtopFailure(body: String): Boolean {
        if (body.isBlank() || body.trim() == "null") return true
        val retIdx = body.indexOf("\"ret\"")
        if (retIdx < 0) return false
        val seg = body.substring(retIdx, minOf(body.length, retIdx + 120))
        return seg.contains("\"FAIL") || seg.contains("FAIL_SYS") || seg.contains("FAIL_BIZ")
    }

    /**
     * 处理失败逻辑：计数、报警、熔断
     */
    private fun handleFailure(method: String, reason: String) {
        val maxCount = (BaseModel.setMaxErrorCount.value ?: 8).coerceAtLeast(1)
        val currentCount = circuit.failure(maxCount)

        Log.debug(TAG, "Mtop 响应异常 ($currentCount/$maxCount) | Method: $method | Reason: $reason")

        // 触发兜底阈值
        if (currentCount == maxCount) {
            CoroutineTaskRunner.cooldownUntil = maxOf(CoroutineTaskRunner.cooldownUntil, System.currentTimeMillis() + 60_000L)
            Log.record(TAG, "🔴 连续失败次数达到阈值[$maxCount]；停止本轮后续请求并冷却 60 秒")
            if (BaseModel.errNotify.value) {
                val msg = "${TimeUtil.getTimeStr()} | 请求连续失败已达阈值[$maxCount]"
                Notify.sendNewNotification(msg, "桃桃签请求连续失败")
            }
        }
    }

    /**
     * 网络层失败单独处理：不计入业务失败额度。
     * 客户端侧明确未发出的断网（ANDROID_SYS_NETWORK_ERROR 等）连续 3 次即暂停本轮后续请求，
     * 不加冷却，也不拉黑任务。
     */
    private fun handleNetworkFailure(method: String, detail: String, unsentClientNetwork: Boolean = false) {
        if (unsentClientNetwork) {
            val currentCount = circuit.unsentNetworkFailure(3)
            Log.debug(TAG, "客户端断网 ($currentCount/3) | Method: $method | $detail（不计入业务失败）")
            if (currentCount == 3) {
                Log.record(TAG, "⚠️ 检测到淘宝后台断网（连续 3 次），已提前暂停本轮（未拉黑任务）")
            }
            return
        }
        val maxCount = (BaseModel.setMaxErrorCount.value ?: 8).coerceAtLeast(1)
        val currentCount = circuit.networkFailure(maxCount)
        val limit = (maxCount * 3).coerceAtLeast(6)
        Log.debug(TAG, "网络不可用 ($currentCount/$limit) | Method: $method | $detail（不计入业务失败）")
        if (currentCount == limit) {
            CoroutineTaskRunner.cooldownUntil = maxOf(CoroutineTaskRunner.cooldownUntil, System.currentTimeMillis() + 60_000L)
            Log.record(TAG, "🔴 连续网络错误[$limit]次；本轮暂停请求并冷却 60 秒（检查设备网络）")
        }
    }

    /** 从 mtop 响应正文里读 retCode，用于区分"网络没通"和"接口被拒"。 */
    private fun extractRetCode(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val idx = body.indexOf("\"retCode\"")
        if (idx < 0) return null
        val seg = body.substring(idx, minOf(body.length, idx + 120))
        val m = Regex("\"retCode\"\\s*:\\s*\"([^\"]+)\"").find(seg) ?: return null
        return m.groupValues.getOrNull(1)
    }

    private fun isNetworkRetCode(code: String?): Boolean {
        if (code == null) return false
        return code.contains("NETWORK") || code.contains("NO_NETWORK") || code.contains("TIMEOUT")
    }
    /**
     * 获取 RpcBridge 实例
     */
    private fun getRpcBridge(): RpcBridge? {
        var bridge = ApplicationHook.rpcBridge
        if (bridge == null) {
            CoroutineUtils.sleepCompat(1000)
            bridge = ApplicationHook.rpcBridge
        }
        return bridge
    }

    // ================== 公开 API ==================

    @JvmStatic
    fun requestString(
        method: String,
        data: String,
        version: String = "1.0",
        needEcode: Boolean = false,
        tryCount: Int = 1,
        retryInterval: Int = 1500
    ): String {
        val entity = RpcEntity(
            requestMethod = method,
            requestData = data,
            version = version,
            needEcode = needEcode
        )
        return executeRpc(entity) { bridge ->
            bridge.requestString(entity, tryCount, retryInterval)
        }
    }

    @JvmStatic
    fun requestString(rpcEntity: RpcEntity): String {
        return executeRpc(rpcEntity) { bridge ->
            bridge.requestString(rpcEntity, 2, 1000)
        }
    }

    @JvmStatic
    fun requestString(rpcEntity: RpcEntity, tryCount: Int, retryInterval: Int): String {
        return executeRpc(rpcEntity) { bridge ->
            bridge.requestString(rpcEntity, tryCount, retryInterval)
        }
    }

    @JvmStatic
    fun requestString(method: String?, data: String?): String {
        if (method == null) return ""
        val entity = RpcEntity(requestMethod = method, requestData = data ?: "{}")
        return executeRpc(entity) { bridge ->
            bridge.requestString(entity, 2, 1000)
        }
    }

    @JvmStatic
    fun requestString(method: String?, data: String?, relation: String?): String {
        if (method == null) return ""
        val entity = RpcEntity(requestMethod = method, requestData = data ?: "{}", requestRelation = relation)
        return executeRpc(entity) { bridge ->
            bridge.requestString(entity, 2, 1000)
        }
    }

    @JvmStatic
    fun requestString(
        method: String?,
        data: String?,
        appName: String?,
        methodName: String?,
        facadeName: String?
    ): String {
        if (method == null) return ""
        val entity = RpcEntity(requestMethod = method, requestData = data ?: "{}", appName = appName, methodName = methodName, facadeName = facadeName)
        return executeRpc(entity) { bridge ->
            bridge.requestString(entity, 2, 1000)
        }
    }

    @JvmStatic
    fun requestString(method: String?, data: String?, tryCount: Int, retryInterval: Int): String {
        if (method == null) return ""
        val entity = RpcEntity(requestMethod = method, requestData = data ?: "{}")
        return executeRpc(entity) { bridge ->
            bridge.requestString(entity, tryCount, retryInterval)
        }
    }

    @JvmStatic
    fun requestString(
        method: String?,
        data: String?,
        relation: String?,
        tryCount: Int,
        retryInterval: Int
    ): String {
        if (method == null) return ""
        val entity = RpcEntity(requestMethod = method, requestData = data ?: "{}", requestRelation = relation)
        return executeRpc(entity) { bridge ->
            bridge.requestString(entity, tryCount, retryInterval)
        }
    }

    @JvmStatic
    fun requestObject(rpcEntity: RpcEntity?, tryCount: Int, retryInterval: Int) {
        if (rpcEntity == null || isCircuitOpen()) return
        val bridge = getRpcBridge() ?: run {
            handleFailure("Network/Bridge Unavailable", "网络或Bridge不可用")
            return
        }
        if (isCircuitOpen()) return
        try {
            val response = bridge.requestObject(rpcEntity, tryCount, retryInterval)?.responseString
            if (response.isNullOrBlank() || isMtopFailure(response)) handleFailure(rpcEntity.requestMethod ?: "Unknown", "返回数据为空或失败")
            else circuit.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.printStackTrace(TAG, "requestObject 异常: ${rpcEntity.methodName}", e)
            handleFailure(rpcEntity.requestMethod ?: "Unknown", "请求异常")
        }
    }
}
