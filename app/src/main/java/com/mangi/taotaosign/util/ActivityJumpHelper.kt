package com.mangi.taotaosign.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import com.mangi.taotaosign.hook.ApplicationHook
import com.mangi.taotaosign.hook.AutomatedTrafficGuard
import com.mangi.taotaosign.model.BaseModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 外部应用与第三方任务 Activity 跳转执行器
 * 支持两种模式：
 * 1. 虚假跳转模式（默认）：在进程内模拟跳转触发与停留，前台保持淘宝不切出，并全程落盘审计日志；
 * 2. 真实跳转模式：通过真实的 Activity / Intent 唤起第三方客户端并在停留后切回淘宝。
 */
object ActivityJumpHelper {

    data class FakeJumpSelfTestResult(
        val ok: Boolean,
        val summary: String,
        val auditLine: String
    )

    /**
     * 执行外部应用跳转（虚假跳转或真实拉起后切回）
     * @param resolvedAction 外部 Scheme 链接 (如 ksnebula://... snssdk143://... cainiao://...)
     * @param landingUrl 外部落地页链接 (当未安装对应 App 时的回退网页)
     * @param stayDurationMs 外部应用停留时长 (毫秒，默认 4500ms)
     * @param fakeJump 是否使用虚假跳转（默认读取 BaseModel.fakeExternalJump）
     * @param board 所属板块标识 (coin / farm / d11 / test)
     * @param taskTitle 任务标题
     * @param source 调用来源 (TASK / SELF_TEST)
     * @param logger 状态日志回调
     * @return 是否成功触发跳转
     */
    suspend fun jumpToExternalApp(
        resolvedAction: String,
        landingUrl: String = "",
        stayDurationMs: Long = 4500L,
        fakeJump: Boolean = JumpTaskPolicy.isDefaultFakeMode(BaseModel.jumpExecutionMode.value),
        board: String = "unknown",
        taskTitle: String = "",
        source: String = "TASK",
        quickFlash: Boolean = false,
        logger: (String) -> Unit = {}
    ): Boolean {
        if (fakeJump) {
            return simulateFakeJump(
                resolvedAction = resolvedAction,
                landingUrl = landingUrl,
                stayDurationMs = stayDurationMs,
                board = board,
                taskTitle = taskTitle,
                source = source,
                logger = logger
            )
        }
        return jumpToExternalAppReal(
            resolvedAction = resolvedAction,
            landingUrl = landingUrl,
            stayDurationMs = stayDurationMs,
            board = board,
            taskTitle = taskTitle,
            source = source,
            quickFlash = quickFlash,
            logger = logger
        )
    }

    /**
     * 虚假跳转：触发可被拦截的进程内跳转信号（或安全降级为纯停留模拟），
     * 全程保持淘宝在前台不切出，绝不真正拉起外部 Activity，并将结果落盘至 fake_jump.log。
     */
    suspend fun simulateFakeJump(
        resolvedAction: String,
        landingUrl: String = "",
        stayDurationMs: Long = 4500L,
        board: String = "unknown",
        taskTitle: String = "",
        source: String = "TASK",
        logger: (String) -> Unit = {}
    ): Boolean {
        val targetLabel = FakeJumpCoordinator.describeTarget(resolvedAction, landingUrl)
        val stayText = DurationFormatter.format(stayDurationMs)
        val hookInstalled = FakeJumpCoordinator.isHookInstalled()
        val currentAct = ApplicationHook.topActivity?.get()
        val fgBefore = currentAct?.javaClass?.simpleName ?: "NONE"
        val startedElapsed = SystemClock.elapsedRealtime()
        val canDispatchIntercepted = hookInstalled &&
            currentAct != null &&
            !currentAct.isFinishing &&
            !currentAct.isDestroyed &&
            FakeJumpCoordinator.isDispatchableExternalScheme(resolvedAction)

        var intercepted = false
        if (canDispatchIntercepted) {
            val targetAct = currentAct!!
            withContext(Dispatchers.Main) {
                AutomatedTrafficGuard.runAutomated("fake_jump") {
                    val token = FakeJumpCoordinator.arm(resolvedAction)
                    try {
                        val fakeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(resolvedAction)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            putExtra(FakeJumpCoordinator.EXTRA_FAKE_JUMP_TOKEN, token)
                        }
                        targetAct.startActivity(fakeIntent)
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

        val fgAfter = ApplicationHook.topActivity?.get()?.javaClass?.simpleName ?: "NONE"
        val pausedDuringJump = ApplicationHook.lastActivityPausedAtMs > startedElapsed
        val record = FakeJumpAuditRecord(
            source = source,
            mode = if (intercepted) "FAKE_INTERCEPTED" else "FAKE_SILENT",
            board = board,
            taskTitle = taskTitle.ifBlank { targetLabel },
            target = targetLabel,
            hookInstalled = hookInstalled,
            intercepted = intercepted,
            pausedDuringJump = pausedDuringJump,
            fgBefore = fgBefore,
            fgAfter = fgAfter,
            stayMs = stayDurationMs,
            outcome = if (!pausedDuringJump) "PASS" else "PAUSED_OBSERVED"
        )
        runCatching { FakeJumpAuditStore.append(record) }

        if (!pausedDuringJump) {
            logger("🎭 虚假跳转停留完成（前台未切出：$fgAfter，已落盘 fake_jump.log），继续服务端查验与结算")
        } else {
            logger("⚠️ 虚假跳转停留完成，但期间检测到前台页面暂停（$fgBefore -> $fgAfter，已落盘 fake_jump.log），请核查")
        }
        return true
    }

    /**
     * 记录纯协议级伪装任务（如网赚视频、s.click即点即结、端内HTTP跳转）到 fake_jump.log，便于统一核对。
     */
    fun recordProtocolAudit(
        board: String,
        taskTitle: String,
        target: String,
        stayMs: Long,
        outcome: String = "PASS",
        source: String = "TASK"
    ) {
        val fg = ApplicationHook.topActivity?.get()?.javaClass?.simpleName ?: "NONE"
        val record = FakeJumpAuditRecord(
            source = source,
            mode = "FAKE_PROTOCOL",
            board = board,
            taskTitle = taskTitle,
            target = target,
            hookInstalled = FakeJumpCoordinator.isHookInstalled(),
            intercepted = true,
            pausedDuringJump = false,
            fgBefore = fg,
            fgAfter = fg,
            stayMs = stayMs,
            outcome = outcome
        )
        runCatching { FakeJumpAuditStore.append(record) }
    }

    /**
     * 虚假跳转专项自检：在宿主淘宝进程内执行一次完整的虚假跳转验证，检查拦截链路与前台保持情况，并落盘记录。
     */
    suspend fun runFakeJumpSelfTest(
        targetUri: String = "alipays://platformapi/startapp?appId=20000067",
        stayDurationMs: Long = 1500L
    ): FakeJumpSelfTestResult {
        if (!FakeJumpCoordinator.isDispatchableExternalScheme(targetUri)) {
            val invalidMsg = "❌ 虚假跳转测试未执行：目标链接不是受支持的外部应用 Scheme"
            Log.record("FakeJumpTest", invalidMsg)
            return FakeJumpSelfTestResult(ok = false, summary = invalidMsg, auditLine = "")
        }

        val targetLabel = FakeJumpCoordinator.describeTarget(targetUri, "")
        val hookInstalled = FakeJumpCoordinator.isHookInstalled()
        val strategyMode = JumpExecutionMode.fromCode(BaseModel.jumpExecutionMode.value)
        val currentAct = ApplicationHook.topActivity?.get()
        val fgBefore = currentAct?.javaClass?.simpleName ?: "NONE"
        val startedElapsed = SystemClock.elapsedRealtime()
        val canDispatchIntercepted = hookInstalled &&
            currentAct != null &&
            !currentAct.isFinishing &&
            !currentAct.isDestroyed

        var intercepted = false
        if (canDispatchIntercepted) {
            val targetAct = currentAct!!
            withContext(Dispatchers.Main) {
                AutomatedTrafficGuard.runAutomated("fake_jump_test") {
                    val token = FakeJumpCoordinator.arm(targetUri)
                    try {
                        val fakeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUri)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            putExtra(FakeJumpCoordinator.EXTRA_FAKE_JUMP_TOKEN, token)
                        }
                        targetAct.startActivity(fakeIntent)
                    } catch (_: Throwable) {
                    } finally {
                        intercepted = FakeJumpCoordinator.wasIntercepted(token)
                        FakeJumpCoordinator.disarm(token)
                    }
                }
            }
        }

        delay(stayDurationMs)

        val fgAfter = ApplicationHook.topActivity?.get()?.javaClass?.simpleName ?: "NONE"
        val pausedDuringJump = ApplicationHook.lastActivityPausedAtMs > startedElapsed
        val ok = !pausedDuringJump && (intercepted || fgBefore == "NONE")
        val record = FakeJumpAuditRecord(
            source = "SELF_TEST",
            mode = if (intercepted) "FAKE_INTERCEPTED" else "FAKE_SILENT",
            board = "test",
            taskTitle = "虚假跳转专项测试",
            target = targetLabel,
            hookInstalled = hookInstalled,
            intercepted = intercepted,
            pausedDuringJump = pausedDuringJump,
            fgBefore = fgBefore,
            fgAfter = fgAfter,
            stayMs = stayDurationMs,
            outcome = if (ok) "PASS" else "CHECK"
        )
        val auditLine = runCatching { FakeJumpAuditStore.append(record) }.getOrDefault("")
        val hookText = if (hookInstalled) "已挂载" else "未挂载"
        val interceptText = when {
            intercepted -> "已成功拦截（未拉起外部应用）"
            fgBefore == "NONE" -> "淘宝不在前台，已静默模拟（打开淘宝页面再测可验证拦截链路）"
            else -> "未触发拦截，已走静默模拟"
        }
        val fgNote = if (pausedDuringJump) "期间检测到 Activity onPause（可能发生切换）" else "期间未发生切换"
        val header = if (ok) "✅ 虚假跳转测试通过（前台未切出）" else "⚠️ 虚假跳转测试完成（请核对状态）"
        val summary = buildString {
            appendLine(header)
            appendLine("目标 Scheme：$targetLabel")
            appendLine("Hook 状态：$hookText | 拦截结果：$interceptText")
            appendLine("前台页面：$fgBefore -> $fgAfter（$fgNote）")
            appendLine("跳转执行策略：${strategyMode.label}")
            append("落盘记录：fake_jump.log（已写入）")
        }
        Log.record("FakeJumpTest", "$header | target=$targetLabel | hook=$hookInstalled | intercepted=$intercepted | fg=$fgBefore->$fgAfter")
        return FakeJumpSelfTestResult(ok = ok, summary = summary, auditLine = auditLine)
    }

    private suspend fun jumpToExternalAppReal(
        resolvedAction: String,
        landingUrl: String = "",
        stayDurationMs: Long = 4500L,
        board: String = "unknown",
        taskTitle: String = "",
        source: String = "TASK",
        quickFlash: Boolean = false,
        logger: (String) -> Unit = {}
    ): Boolean {
        val targetLabel = FakeJumpCoordinator.describeTarget(resolvedAction, landingUrl)
        val currentAct = ApplicationHook.topActivity?.get()
        val taobaoTaskId = currentAct?.taskId ?: -1
        val fgBefore = currentAct?.javaClass?.simpleName ?: "NONE"
        val startedElapsed = SystemClock.elapsedRealtime()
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
            val record = FakeJumpAuditRecord(
                source = source,
                mode = if (quickFlash) "QUICK_FLASH_REAL" else "REAL_JUMP",
                board = board,
                taskTitle = taskTitle.ifBlank { targetLabel },
                target = targetLabel,
                hookInstalled = FakeJumpCoordinator.isHookInstalled(),
                intercepted = false,
                pausedDuringJump = false,
                fgBefore = fgBefore,
                fgAfter = fgBefore,
                stayMs = 0L,
                outcome = "REAL_FAILED"
            )
            runCatching { FakeJumpAuditStore.append(record) }
            return false
        }

        return try {
            val appType = if (isSchemeIntent) "客户端App" else "落地页"
            if (quickFlash) {
                targetIntent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                logger("⚡ 端外快闪跳转启动外部$appType（预计 ${DurationFormatter.format(stayDurationMs)} 秒回）...")
            } else {
                logger("📱 正在通过 Activity 拉起外部$appType...")
            }
            withContext(Dispatchers.Main) {
                AutomatedTrafficGuard.runAutomated("real_jump") {
                    val optsBundle = if (quickFlash) {
                        android.app.ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle()
                    } else {
                        null
                    }
                    if (optsBundle != null) {
                        context.startActivity(targetIntent, optsBundle)
                    } else {
                        context.startActivity(targetIntent)
                    }
                }
            }

            // 外部应用前台停留模拟
            delay(stayDurationMs)

            // 自动将淘宝重新拉回前台，并等待淘宝回到前台后再继续发包复查
            val bringBackRequestedAt = SystemClock.elapsedRealtime()
            logger(if (quickFlash) "⚡ 端外快闪落地完成，正在立即拉回淘宝前台..." else "🔙 外部停留完成，自动将淘宝切回前台恢复自动化...")
            val bringBackIntent = pm.getLaunchIntentForPackage("com.taobao.taobao")?.apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                if (quickFlash) addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            withContext(Dispatchers.Main) {
                AutomatedTrafficGuard.runAutomated("real_jump") {
                    if (taobaoTaskId > 0) {
                        runCatching {
                            (context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)
                                ?.moveTaskToFront(taobaoTaskId, 0)
                        }
                    }
                    if (bringBackIntent != null) {
                        val optsBundle = if (quickFlash) {
                            android.app.ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle()
                        } else {
                            null
                        }
                        if (optsBundle != null) {
                            context.startActivity(bringBackIntent, optsBundle)
                        } else {
                            context.startActivity(bringBackIntent)
                        }
                    }
                }
            }
            val waitDeadline = SystemClock.elapsedRealtime() + 8000L
            while (SystemClock.elapsedRealtime() < waitDeadline) {
                if (ApplicationHook.lastActivityResumedAtMs >= bringBackRequestedAt) break
                delay(250L)
            }
            delay(500L) // 等待页面生命周期与网络通道完全恢复
            val fgAfter = ApplicationHook.topActivity?.get()?.javaClass?.simpleName ?: "NONE"
            val pausedDuringJump = ApplicationHook.lastActivityPausedAtMs > startedElapsed
            val record = FakeJumpAuditRecord(
                source = source,
                mode = if (quickFlash) "QUICK_FLASH_REAL" else "REAL_JUMP",
                board = board,
                taskTitle = taskTitle.ifBlank { targetLabel },
                target = targetLabel,
                hookInstalled = FakeJumpCoordinator.isHookInstalled(),
                intercepted = false,
                pausedDuringJump = pausedDuringJump,
                fgBefore = fgBefore,
                fgAfter = fgAfter,
                stayMs = stayDurationMs,
                outcome = "REAL_DONE"
            )
            runCatching { FakeJumpAuditStore.append(record) }
            true
        } catch (e: Throwable) {
            logger("⚠️ 拉起外部应用异常: ${e.message}")
            val fgAfter = ApplicationHook.topActivity?.get()?.javaClass?.simpleName ?: "NONE"
            val pausedDuringJump = ApplicationHook.lastActivityPausedAtMs > startedElapsed
            val record = FakeJumpAuditRecord(
                source = source,
                mode = if (quickFlash) "QUICK_FLASH_REAL" else "REAL_JUMP",
                board = board,
                taskTitle = taskTitle.ifBlank { targetLabel },
                target = targetLabel,
                hookInstalled = FakeJumpCoordinator.isHookInstalled(),
                intercepted = false,
                pausedDuringJump = pausedDuringJump,
                fgBefore = fgBefore,
                fgAfter = fgAfter,
                stayMs = 0L,
                outcome = "REAL_FAILED"
            )
            runCatching { FakeJumpAuditStore.append(record) }
            false
        }
    }
}
