package com.mangi.taotaosign.task

import com.mangi.taotaosign.hook.RequestManager
import com.mangi.taotaosign.util.Log
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.random.Random

/**
 * 淘系金币庄园/双11通用浏览停留心跳管理器
 * 对齐官方真实的 mtop.coingame.branch.query (pageStayDuration_5000) 心跳链路
 */
object BrowseHeartbeat {
    private const val TAG = "BrowseHeartbeat"

    enum class HeartbeatOutcome {
        OK,
        NETWORK_ERROR,
        REJECTED,
        SESSION_CHANGED
    }

    internal fun classifyBeatResponse(
        response: String,
        circuitOpen: Boolean,
        retCode: String?
    ): HeartbeatOutcome {
        if (circuitOpen || response.isBlank()) return HeartbeatOutcome.NETWORK_ERROR
        if (retCode != null && (retCode.contains("NETWORK") || retCode.contains("NO_NETWORK") || retCode.contains("TIMEOUT"))) {
            return HeartbeatOutcome.NETWORK_ERROR
        }
        return if (response.contains("SUCCESS")) HeartbeatOutcome.OK else HeartbeatOutcome.REJECTED
    }

    /**
     * 发送浏览心跳脉冲 (每 5 秒一拍，每拍停留 4~6 秒)
     * @param durationSec 目标停留总秒数 (如 15 秒)
     * @param asac 最新抓取的安全凭证
     * @param title 任务标题 (用于日志输出)
     * @param bizCode 业务码 (默认 "coinTown")
     * @return 若全部心跳成功则返回 true；否则返回 false
     */
    suspend fun sendHeartbeats(
        durationSec: Int = 15,
        asac: String,
        title: String = "",
        bizCode: String = "coinTown",
        logger: ((String) -> Unit)? = null,
        sessionValid: () -> Boolean = { true }
    ): Boolean = sendHeartbeatsWithOutcome(
        durationSec = durationSec,
        asac = asac,
        title = title,
        bizCode = bizCode,
        logger = logger,
        sessionValid = sessionValid
    ) == HeartbeatOutcome.OK

    /**
     * 发送浏览心跳脉冲并返回区分网络故障与业务拒绝的结果，避免网络抖动误写整日黑名单。
     */
    suspend fun sendHeartbeatsWithOutcome(
        durationSec: Int = 15,
        asac: String,
        title: String = "",
        bizCode: String = "coinTown",
        logger: ((String) -> Unit)? = null,
        sessionValid: () -> Boolean = { true }
    ): HeartbeatOutcome {
        val effectiveAsac = asac.ifEmpty { com.mangi.taotaosign.hook.AsacManager.latestAsac }
        val beats = Math.max(1, durationSec / 5)
        val logMsg: (String) -> Unit = { msg ->
            if (logger != null) logger(msg) else Log.record(TAG, msg)
        }
        logMsg("💓 [$title] 启动真实浏览心跳链路 (计划 $beats 拍，每拍 ~5秒)...")

        for (i in 0 until beats) {
            if (!sessionValid()) {
                logMsg("[$title] 淘宝账号状态变化，停止后续心跳")
                return HeartbeatOutcome.SESSION_CHANGED
            }
            if (RequestManager.isCircuitOpen()) {
                logMsg("⚠️ [$title] 请求熔断已打开，停止第 ${i + 1}/$beats 拍心跳")
                return HeartbeatOutcome.NETWORK_ERROR
            }
            val params = JSONObject().apply {
                put("miniappSourceChannel", "homepage")
                put("uniapp_page", "home")
                put("pha_h5", "true")
                put("aio_x_id", "8681344")
                put("x-ssr", "true")
                put("x-sec", "wua")
                put("utparam", "{\"ranger_buckets_native\":\"tsp6443_32421_standardVersion\"}")
                put("spm", "a2141.1.iconsv5.3")
                put("uniapp_id", "1011525")
                put("pha_nav", "true")
                put("asac", effectiveAsac)
                put("disableNav", "YES")
                put("hd_from", "tbHome")
                put("scm", "1007.home_icon.lingjb.d")
                put("data", JSONObject().apply {
                    put("benefitId", "")
                    put("triggerChannel", "")
                })
                put("shieldPop", true)
                put("shieldPopScene", "")
                put("hasFlashSaleEntrance", true)
                put("hasFlashDeductEntrance", true)
                put("hasFlightsEntrance", false)
                put("hasCouponPackageGrid", false)
                put("hasFlightsGrid", false)
                put("timestamp", System.currentTimeMillis())
                put("entryEreaType", "grid5")
                put("showWidget", true)
                put("isMsgSub", true)
                put("firstEnterPage", i == 0)
            }

            val queryReq = JSONObject().apply {
                put("bizCode", bizCode)
                put("touchPointCode", "pageStayDuration_5000")
                put("asac", effectiveAsac)
                put("params", params.toString())
            }

            val ok = RequestManager.requestString(
                "mtop.coingame.branch.query",
                queryReq.toString(),
                version = "1.0",
                needEcode = true
            )

            if (!sessionValid()) {
                logMsg("[$title] 淘宝账号状态变化，停止处理心跳回执")
                return HeartbeatOutcome.SESSION_CHANGED
            }

            val retCode = RequestManager.lastResponseRetCode()
            when (classifyBeatResponse(ok, RequestManager.isCircuitOpen(), retCode)) {
                HeartbeatOutcome.NETWORK_ERROR -> {
                    val reason = retCode?.takeIf { it.isNotBlank() } ?: "空响应/熔断"
                    logMsg("⚠️ [$title] 浏览心跳第 ${i + 1}/$beats 拍网络异常($reason)，停止后续心跳")
                    return HeartbeatOutcome.NETWORK_ERROR
                }
                HeartbeatOutcome.REJECTED -> {
                    logMsg("⚠️ [$title] 浏览心跳第 ${i + 1}/$beats 拍未成功: " +
                            (if (ok.length > 80) ok.take(80) else ok))
                    return HeartbeatOutcome.REJECTED
                }
                HeartbeatOutcome.SESSION_CHANGED -> return HeartbeatOutcome.SESSION_CHANGED
                HeartbeatOutcome.OK -> Unit
            }

            logMsg("💓 [$title] 浏览心跳第 ${i + 1}/$beats 拍收到网关响应，业务状态未确认")
            val sleepMs = 4000L + Random.nextLong(2000L)
            delay(sleepMs)
        }
        return HeartbeatOutcome.OK
    }
}
