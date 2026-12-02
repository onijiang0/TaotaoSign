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

    /**
     * 发送浏览心跳脉冲 (每 5 秒一拍，每拍停留 4~6 秒)
     * @param durationSec 目标停留总秒数 (如 15 秒)
     * @param asac 最新抓取的安全凭证
     * @param title 任务标题 (用于日志输出)
     * @param bizCode 业务码 (默认 "coinTown")
     * @return 若全部心跳成功则返回 true；若任一心跳被拒则返回 false (守门)
     */
    suspend fun sendHeartbeats(
        durationSec: Int = 15,
        asac: String,
        title: String = "",
        bizCode: String = "coinTown",
        logger: ((String) -> Unit)? = null,
        sessionValid: () -> Boolean = { true }
    ): Boolean {
        val effectiveAsac = asac.ifEmpty { com.mangi.taotaosign.hook.AsacManager.latestAsac }
        val beats = Math.max(1, durationSec / 5)
        val logMsg: (String) -> Unit = { msg ->
            if (logger != null) logger(msg) else Log.record(TAG, msg)
        }
        logMsg("💓 [$title] 启动真实浏览心跳链路 (计划 $beats 拍，每拍 ~5秒)...")

        for (i in 0 until beats) {
            if (!sessionValid()) {
                logMsg("[$title] 淘宝账号状态变化，停止后续心跳")
                return false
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
                return false
            }

            if (!ok.contains("SUCCESS")) {
                logMsg("⚠️ [$title] 浏览心跳第 ${i + 1}/$beats 拍未成功: " +
                        (if (ok.length > 80) ok.take(80) else ok))
                return false
            }

            logMsg("💓 [$title] 浏览心跳第 ${i + 1}/$beats 拍收到网关响应，业务状态未确认")
            val sleepMs = 4000L + Random.nextLong(2000L)
            delay(sleepMs)
        }
        return true
    }
}
