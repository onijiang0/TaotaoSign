package com.mangi.taotaosign.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.mangi.taotaosign.hook.ApplicationHook
import com.mangi.taotaosign.hook.AutomatedTrafficGuard
import com.mangi.taotaosign.model.BaseModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 外部应用与第三方任务 Activity 跳转执行器
 * 支持两种模式：
 * 1. 虚假跳转模式（默认）：在进程内模拟跳转触发与停留，前台保持淘宝不切出；
 * 2. 真实跳转模式：通过真实的 Activity / Intent 唤起第三方客户端并在停留后切回淘宝。
 */
object ActivityJumpHelper {

    /**
     * 执行外部应用跳转（虚假跳转或真实拉起后切回）
     * @param resolvedAction 外部 Scheme 链接 (如 ksnebula://... snssdk143://... cainiao://...)
     * @param landingUrl 外部落地页链接 (当未安装对应 App 时的回退网页)
     * @param stayDurationMs 外部应用停留时长 (毫秒，默认 4500ms)
     * @param fakeJump 是否使用虚假跳转（默认读取 BaseModel.fakeExternalJump）
     * @param logger 状态日志回调
     * @return 是否成功触发跳转
     */
    suspend fun jumpToExternalApp(
        resolvedAction: String,
        landingUrl: String = "",
        stayDurationMs: Long = 4500L,
        fakeJump: Boolean = BaseModel.fakeExternalJump.value,
        logger: (String) -> Unit = {}
    ): Boolean {
        if (fakeJump) {
            return simulateFakeJump(
                resolvedAction = resolvedAction,
                landingUrl = landingUrl,
                stayDurationMs = stayDurationMs,
                logger = logger
            )
        }
        return jumpToExternalAppReal(
            resolvedAction = resolvedAction,
            landingUrl = landingUrl,
            stayDurationMs = stayDurationMs,
            logger = logger
        )
    }

    /**
     * 虚假跳转：触发可被拦截的进程内跳转信号（或安全降级为纯停留模拟），
     * 全程保持淘宝在前台不切出，绝不真正拉起外部 Activity。
     */
    suspend fun simulateFakeJump(
        resolvedAction: String,
        landingUrl: String = "",
        stayDurationMs: Long = 4500L,
        logger: (String) -> Unit = {}
    ): Boolean {
        val targetLabel = FakeJumpCoordinator.describeTarget(resolvedAction, landingUrl)
        val stayText = DurationFormatter.format(stayDurationMs)
        val currentAct = ApplicationHook.topActivity?.get()
        val canDispatchIntercepted = FakeJumpCoordinator.isHookInstalled() &&
            currentAct != null &&
            !currentAct.isFinishing &&
            !currentAct.isDestroyed &&
            FakeJumpCoordinator.isDispatchableExternalScheme(resolvedAction)

        var intercepted = false
        if (canDispatchIntercepted) {
            withContext(Dispatchers.Main) {
                AutomatedTrafficGuard.runAutomated("fake_jump") {
                    val token = FakeJumpCoordinator.arm(resolvedAction)
                    try {
                        val fakeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(resolvedAction)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            putExtra(FakeJumpCoordinator.EXTRA_FAKE_JUMP_TOKEN, token)
                        }
                        currentAct!!.startActivity(fakeIntent)
                    } catch (_: Throwable) {
                    } finally {
                        intercepted = FakeJumpCoordinator.wasIntercepted(token)
                        FakeJumpCoordinator.disarm(token)
                    }
                }
            }
        }

        if (intercepted) {
            logger("🎭 虚假跳转已触发（目标: $targetLabel，前台保持不变，停留 $stayText）...")
        } else {
            logger("🎭 虚假跳转模拟中（目标: $targetLabel，前台保持不变，停留 $stayText）...")
        }

        delay(stayDurationMs)
        logger("🎭 虚假跳转停留完成（前台未切出），继续服务端查验与结算")
        return true
    }

    private suspend fun jumpToExternalAppReal(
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
