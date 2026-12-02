package com.mangi.taotaosign.hook

import android.content.Context
import com.mangi.taotaosign.util.Log
import java.util.Collections

/**
 * asac 凭据持久化与动态更新管理器 (对齐原版 Main.java v5.4)
 *
 * 铁律 2 实现要点：
 *  - 单个任务返回 `REQUEST_SOURCE_REJECT` / `task_not_complete` 属于**该任务的业务特征**，
 *    严禁因此清空全局 asac —— 否则双11/淘金币后续全部正常任务会集体阵亡。
 *  - 只有**多个不同任务**连续报出凭据级错误 (`request_auth_failed` / session 过期等)，
 *    才说明 asac 真的过期了，此时才失效，等待 SPY 从宿主真实流量中重新捕获。
 */
object AsacManager {
    private const val TAG = "AsacManager"
    private const val ASAC_SP = "last_asac"

    /**
     * 判定为「凭据级失败」的错误特征。
     * 只有命中这些特征才可能是 asac 过期，业务性拒绝不在其中。
     */
    private val CREDENTIAL_FAILURE_MARKERS = arrayOf(
        "request_auth_failed",
        "REQUEST_AUTH_FAILED",
        "FAIL_SYS_SESSION_EXPIRED",
        "SESSION_EXPIRED",
        "FAIL_SYS_ILLEGAL_ACCESS",
        "ILLEGAL_ACCESS",
        "token_invalid",
        "TOKEN_INVALID",
        "asac_invalid",
        "ASAC_INVALID"
    )

    /** 触发失效所需的「不同任务」连续报错次数（避免单个任务误伤全局凭据） */
    private const val INVALIDATE_THRESHOLD = 3

    /** 两次失效之间的最小间隔，防止频繁重取 */
    private const val INVALIDATE_COOLDOWN_MS = 5 * 60 * 1000L

    @Volatile
    var latestAsac: String = ""
        private set

    private val credentialFailureKeys: MutableSet<String> =
        Collections.synchronizedSet(LinkedHashSet<String>())

    @Volatile
    private var lastInvalidateAt: Long = 0L

    fun load(context: Context?) {
        if (context == null) return
        try {
            val sp = context.getSharedPreferences("taotaosign", Context.MODE_PRIVATE)
            val v = sp.getString(ASAC_SP, "")
            if (!v.isNullOrBlank() && v.length >= 8) {
                latestAsac = v
                Log.debug(TAG, "asac 已从持久化恢复")
            }
        } catch (_: Throwable) {}
    }

    fun updateAsac(context: Context?, asac: String?) {
        if (asac != null && asac.length >= 8 && asac != latestAsac) {
            latestAsac = asac
            // 拿到新凭据即视为链路恢复，清空失败计数
            credentialFailureKeys.clear()
            Log.record(TAG, "🔑 已捕获并更新 asac")
            try {
                context?.getSharedPreferences("taotaosign", Context.MODE_PRIVATE)
                    ?.edit()
                    ?.putString(ASAC_SP, asac)
                    ?.apply()
            } catch (_: Throwable) {}
        }
    }

    /** 请求成功：说明凭据有效，清空凭据级失败计数 */
    fun reportCredentialSuccess() {
        if (credentialFailureKeys.isNotEmpty()) {
            credentialFailureKeys.clear()
        }
    }

    /** 判断响应文本是否属于凭据级失败（asac 过期类），业务性拒绝返回 false */
    fun isCredentialFailure(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return CREDENTIAL_FAILURE_MARKERS.any { text.contains(it, ignoreCase = true) }
    }

    /**
     * 上报一次凭据级失败。
     * @param taskKey 任务唯一标识（如 "d11::8917::12345"）。用于区分是「同一个任务反复失败」
     *                还是「多个不同任务都失败」—— 只有后者才说明 asac 整体失效。
     * @return true 表示本次已触发 asac 失效（需要等待重新捕获）
     */
    fun reportCredentialFailure(context: Context?, taskKey: String, detail: String = ""): Boolean {
        val now = System.currentTimeMillis()

        // 冷却期内不再重复失效，避免反复清空导致一整天拿不到可用凭据
        if (now - lastInvalidateAt < INVALIDATE_COOLDOWN_MS) {
            Log.debug(TAG, "凭据级失败但在冷却期内，暂不失效 asac ($taskKey)")
            return false
        }

        credentialFailureKeys.add(taskKey)
        val count = credentialFailureKeys.size

        if (count < INVALIDATE_THRESHOLD) {
            // 铁律 2：单个任务被拒绝不清空全局 asac，只提示
            Log.debug(
                TAG,
                "凭据级失败计数 $count/$INVALIDATE_THRESHOLD ($taskKey)" +
                        if (detail.isNotBlank()) " | $detail" else ""
            )
            return false
        }

        val where = credentialFailureKeys.joinToString(", ")
        credentialFailureKeys.clear()
        invalidateAsac(context, "连续 $count 个不同任务报凭据失效: $where")
        return true
    }

    /**
     * 清空 asac 并持久化移除，等待 SPY 从宿主真实请求中重新捕获。
     * 只允许 reportCredentialFailure 达到阈值后调用，或用户手动重置。
     */
    fun invalidateAsac(context: Context?, why: String) {
        lastInvalidateAt = System.currentTimeMillis()
        try {
            latestAsac = ""
            context?.getSharedPreferences("taotaosign", Context.MODE_PRIVATE)
                ?.edit()
                ?.remove(ASAC_SP)
                ?.apply()
            Log.record(TAG, "🔑 asac 已失效清空($why)，等待重新捕获")
        } catch (_: Throwable) {}
    }
}
