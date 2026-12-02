package com.mangi.taotaosign.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.mangi.taotaosign.hook.ApplicationHook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 外部应用与第三方任务 Activity 跳转执行器
 * 负责通过真实的 Activity / Intent 唤起第三方客户端 (快手极速版、美团、头条、菜鸟等)，
 * 并在停留达标后自动将淘宝拉回前台恢复自动化任务流程。
 */
object ActivityJumpHelper {

    /**
     * 执行外部应用跳转并自动切回淘宝
     * @param resolvedAction 外部 Scheme 链接 (如 ksnebula://... snssdk143://... cainiao://...)
     * @param landingUrl 外部落地页链接 (当未安装对应 App 时的回退网页)
     * @param stayDurationMs 外部应用停留时长 (毫秒，默认 4500ms)
     * @param logger 状态日志回调
     * @return 是否成功触发跳转
     */
    suspend fun jumpToExternalApp(
        resolvedAction: String,
        landingUrl: String = "",
        stayDurationMs: Long = 4500L,
        logger: (String) -> Unit = {}
    ): Boolean {
        val currentAct = ApplicationHook.topActivity?.get()
        val context: Context = currentAct ?: ApplicationHook.appContext ?: run {
            logger("无法获取有效的宿主 Context/Activity，放弃跳转")
            return false
        }

        val pm = context.packageManager
        var targetIntent: Intent? = null
        var isSchemeIntent = false

        // 1. 优先尝试解析 Scheme
        if (resolvedAction.isNotBlank()) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(resolvedAction)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(pm) != null) {
                    targetIntent = intent
                    isSchemeIntent = true
                }
            } catch (_: Throwable) {}
        }

        // 2. 若未安装对应 App，尝试解析 LandingUrl 落地页
        if (targetIntent == null && landingUrl.isNotBlank()) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(landingUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(pm) != null) {
                    targetIntent = intent
                }
            } catch (_: Throwable) {}
        }

        if (targetIntent == null) {
            logger("⚠️ 未找到可处理该跳转的应用，且无可用落地页 (已跳过)")
            return false
        }

        return try {
            val appType = if (isSchemeIntent) "客户端App" else "落地页"
            logger("📱 正在通过 Activity 拉起外部$appType...")
            withContext(Dispatchers.Main) {
                context.startActivity(targetIntent)
            }

            // 外部应用前台停留模拟
            delay(stayDurationMs)

            // 自动将淘宝重新拉回前台
            val bringBackIntent = pm.getLaunchIntentForPackage("com.taobao.taobao")?.apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            if (bringBackIntent != null) {
                logger("🔙 外部停留完成，自动将淘宝切回前台恢复自动化...")
                withContext(Dispatchers.Main) {
                    context.startActivity(bringBackIntent)
                }
            }
            delay(1500L) // 等待页面生命周期恢复并触发 onResume
            true
        } catch (e: Throwable) {
            logger("⚠️ 拉起外部应用异常: ${e.message}")
            false
        }
    }
}
