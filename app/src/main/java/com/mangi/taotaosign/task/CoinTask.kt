package com.mangi.taotaosign.task

import com.mangi.taotaosign.data.Status
import com.mangi.taotaosign.hook.ApplicationHook
import com.mangi.taotaosign.hook.AsacManager
import com.mangi.taotaosign.hook.RequestManager
import com.mangi.taotaosign.model.BaseModel
import com.mangi.taotaosign.model.ModelFields
import com.mangi.taotaosign.model.ModelGroup
import com.mangi.taotaosign.model.modelFieldExt.BooleanModelField
import com.mangi.taotaosign.util.ActivityJumpHelper
import com.mangi.taotaosign.util.DurationFormatter
import com.mangi.taotaosign.util.FakeJumpCoordinator
import com.mangi.taotaosign.util.InteractiveTaskFilter
import com.mangi.taotaosign.util.JumpExecutionMode
import com.mangi.taotaosign.util.JumpProtocol
import com.mangi.taotaosign.util.JumpTaskPolicy
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.RandomUtil
import com.mangi.taotaosign.util.TradeTaskFilter
import com.mangi.taotaosign.util.maps.UserMap
import java.io.File
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 淘金币任务模块 (ModelTask)
 */
class CoinTask : ModelTask() {

    internal enum class SignReceipt { CONFIRMED, REPEAT, GATEWAY_EMPTY_DATA, UNCONFIRMED }

    companion object {
        private const val TAG = "CoinTask"
        private const val ACTUAL_CREDIT_NOTICE = "实际入账请以淘宝活动明细为准"

        val coinSign = BooleanModelField("coin_sign", "每日签到", true)
        val coinDailyVisit = BooleanModelField("coin_daily_visit", "每日来访任务", true,
            "执行任务列表里「任务到访得金币」这类每日来访任务；关闭后只做浏览类。")
        val coinAward = BooleanModelField("coin_award", "自动领奖", true)
        val coinQuery = BooleanModelField("coin_query", "任务列表查询与执行", true)
        val coinBonus = BooleanModelField("coin_bonus", "今日累计奖励", true)
        val browseMaster = BooleanModelField("browse_master", "浏览任务总开关", true)

        val browseSystemBrowse = BooleanModelField("browse_system_task_browse", "逛店铺/逛频道类", true)
        val browseTaskBrowse = BooleanModelField("browse_task_browse", "商品浏览类", true)
        val browseTaskJump = BooleanModelField("browse_task_jump", "端内跳转类", true)
        val browseTaskExternal = BooleanModelField("browse_task_external", "外部App跳转类(防风控默认关)", false,
            "默认关闭并跳过强回调外部App，消除 REQUEST_SOURCE_REJECT 拒收风险；如需可在调度策略中切换。")
        val browseCloudsailAd = BooleanModelField(
            "browse_cloudsail_ad",
            "高风控广告浏览(好物沉浸看/搜一搜·默认关)",
            false,
            "此类任务带 coinSecurity/hdSecurity 校验，纯协议缺少真实落地页签名易触发 1 金币降权，默认跳过保号；开启后强制 16-20 秒随机停留且单次最多 2 轮。"
        )
        val browseSystemShare = BooleanModelField("browse_system_task_share", "分享助力类(默认关)", false)
        val browseSystemCustomize = BooleanModelField("browse_system_task_customize", "游戏互动类(默认关)", false)

        // asac 走 AsacManager(SPY 捕获 + 持久化)；硬编码会让鉴权一直失败
        private val latestAsac: String get() = com.mangi.taotaosign.hook.AsacManager.latestAsac

        private fun logCoin(msg: String) = Log.coin(TAG, msg)
        private fun logCoinWarn(msg: String) = Log.coin(TAG, "⚠️ $msg")

        internal fun classifySignResponse(resp: String): SignReceipt {
            if (resp.isBlank()) return SignReceipt.UNCONFIRMED
            val lower = resp.lowercase(Locale.ROOT)
            if (lower.contains("repeat") || lower.contains("already") || resp.contains("已签到")) {
                return SignReceipt.REPEAT
            }
            if (BusinessReceipt.isConfirmed(resp)) {
                return SignReceipt.CONFIRMED
            }
            val root = try {
                Json.parseToJsonElement(resp) as? JsonObject
            } catch (_: Throwable) {
                null
            } ?: return SignReceipt.UNCONFIRMED
            val ret = root["ret"] as? JsonArray
            val retSuccess = ret != null && ret.isNotEmpty() && ret.all { elem ->
                val code = (elem as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                code != null && (code.equals("SUCCESS", true) || code.startsWith("SUCCESS::", true))
            }
            if (!retSuccess) return SignReceipt.UNCONFIRMED
            val data = root["data"] as? JsonObject
            if (data == null || data.isEmpty()) return SignReceipt.GATEWAY_EMPTY_DATA
            val errorCode = (data["errorCode"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val isSuccess = (data["isSuccess"] as? JsonPrimitive)?.booleanOrNull
            if (errorCode.isNotEmpty() && !errorCode.equals("success", true)) return SignReceipt.UNCONFIRMED
            if (isSuccess == false) return SignReceipt.UNCONFIRMED
            // mtop.coingame.collect.reward v3.0 成功时返回 coinBallNum / rewardAmount 等业务载荷而不带 isSuccess
            val hasSignPayload = listOf("coinBallNum", "rewardAmount", "collectSuccess", "coinAmount", "signReward")
                .any { key -> data.containsKey(key) }
            return if (hasSignPayload) SignReceipt.CONFIRMED else SignReceipt.UNCONFIRMED
        }

        internal fun buildSignRequestData(asac: String): String {
            val innerParams = buildJsonObject {
                put("miniappSourceChannel", "homepage")
                put("uniapp_page", "home")
                put("pha_h5", "true")
                put("aio_x_id", "868102834")
                put("x-ssr", "true")
                put("x-sec", "wua")
                put("utparam", "{\"ranger_buckets_native\":\"tsp6443_32421_standardVersion\"}")
                put("spm", "a2141.1.iconsv5.3")
                put("uniapp_id", "1011525")
                put("pha_nav", "true")
                put("asac", asac)
                put("disableNav", "YES")
                put("hd_from", "tbHome")
                put("scm", "1007.home_icon.lingjb.d")
            }.toString()
            return buildJsonObject {
                put("bizCode", "taoCoin")
                put("subBizCode", "coinTown")
                put("source", "signRewardSender")
                put("asac", asac)
                put("extraParams", "{}")
                put("params", innerParams)
                put("page", "signPage")
            }.toString()
        }
    }

    private var failures = TaskFailureSummary()
    @Volatile
    private var allBonusTiersHandledThisRound: Boolean = false
    @Volatile
    private var sessionConfirmedCoins: Long = 0L
    private var downgradedCoinHits: Int = 0
    private fun logCoinFailure(msg: String) {
        failures.record()
        logCoinWarn(msg)
    }
    private fun logCoinError(msg: String) {
        failures.record()
        Log.coin(TAG, "❌ $msg")
        Log.error(TAG, msg)
    }

    override fun getName(): String = "淘金币"
    override fun getGroup(): ModelGroup = ModelGroup.COIN
    override fun getIcon(): String = "svg/group/coin.svg"

    override fun getFields(): ModelFields {
        val f = ModelFields()
        f.addField(coinSign)
        f.addField(coinDailyVisit)
        f.addField(coinAward)
        f.addField(coinQuery)
        f.addField(coinBonus)
        f.addField(browseMaster)
        f.addField(browseSystemBrowse)
        f.addField(browseTaskBrowse)
        f.addField(browseTaskJump)
        f.addField(browseTaskExternal)
        f.addField(browseCloudsailAd)
        f.addField(browseSystemShare)
        f.addField(browseSystemCustomize)
        return f
    }

    override suspend fun runSuspend() {
        failures = TaskFailureSummary()
        allBonusTiersHandledThisRound = false
        sessionConfirmedCoins = 0L
        downgradedCoinHits = 0
        logCoin("💰 淘金币任务开始")

        // 1. 每日签到
        if (coinSign.value) {
            TaskTurnGate.withTurn("coin") { doSign() }
        }

        CoinRoundExecution.run(
            query = { !coinQuery.value || queryAndExecuteTasks() },
            recheck = {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (RequestManager.isCircuitOpen()) {
                    logCoin("连续请求失败，停止累计奖励复查")
                } else if (allBonusTiersHandledThisRound) {
                    // 本轮已确认今日各档位累计奖励均处理完毕，跳过轮末重复查表
                } else if (coinBonus.value || coinAward.value) {
                    TaskTurnGate.withTurn("coin") {
                        logCoin("🔎 本轮结束，重新查询淘金币累计奖励状态")
                        checkAndClaimBonus()
                    }
                } else {
                    logCoin("ℹ️ 本轮结束，累计奖励复查已关闭")
                }
            },
            failures = failures
        )

        logCoin(
            if (sessionConfirmedCoins > 0L) "💰 淘金币任务完成（本轮服务端确认入账 +$sessionConfirmedCoins 淘金币）"
            else "💰 淘金币任务完成"
        )
    }

    private fun doSign() {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        val key = "coin::sign::$today"
        when (Status.readFlagToday(key)) {
            true -> {
                logCoin("淘金币今日已签到(跳过)")
                return
            }
            null -> {
                logCoinFailure("淘金币签到：本地状态不可读，未发送请求")
                return
            }
            false -> Unit
        }
        if (RequestManager.isCircuitOpen()) {
            logCoinFailure("淘金币签到：请求熔断已打开，未发送请求")
            return
        }

        try {
            val account = UserMap.currentUid.orEmpty()
            val journal = ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
            if (account.isBlank() || journal == null) {
                logCoinFailure("淘金币签到：本地状态不可读，无法创建待核实记录")
                return
            }
            if (journal.isPending(account, "coin-sign", "daily", "sign")) {
                logCoinFailure("淘金币签到：已有签到待核实记录，未重复发送（可在淘宝明细核对后手动解除）")
                return
            }
            val asac = latestAsac
            val data = buildSignRequestData(asac)
            val resp = journal.submitOnce(account, "coin-sign", "daily", "sign") {
                RequestManager.requestString("mtop.coingame.collect.reward", data, version = "3.0", needEcode = true)
            } ?: run {
                logCoinFailure("淘金币签到：已有签到待核实记录或存储不可用，未重复发送")
                return
            }
            if (resp.isBlank() && RequestManager.wasLastRequestUnsentNetworkError()) {
                journal.resolveForActiveRun(account, "coin-sign", "daily", "sign")
                logCoinFailure("淘金币签到：网络不可用(${RequestManager.lastResponseRetCode()})，请求未发出")
                return
            }
            when (classifySignResponse(resp)) {
                SignReceipt.CONFIRMED -> {
                    Status.setFlagToday(key)
                    journal.resolveForActiveRun(account, "coin-sign", "daily", "sign")
                    val settled = RewardReceiptExtractor.extractSignReward(resp, "淘金币")
                    settled?.numericAmount?.let { sessionConfirmedCoins += it }
                    logCoin(
                        if (settled != null) "✅ 淘金币签到成功，实际到账 +${settled.amount} ${settled.unit}"
                        else "✅ 淘金币签到请求成功，响应未返回具体到账数，$ACTUAL_CREDIT_NOTICE"
                    )
                }
                SignReceipt.REPEAT -> {
                    Status.setFlagToday(key)
                    journal.resolveForActiveRun(account, "coin-sign", "daily", "sign")
                    logCoin("ℹ️ 淘金币今日已签到过(无需重复签到)")
                }
                SignReceipt.GATEWAY_EMPTY_DATA -> {
                    logCoinFailure("淘金币签到请求已提交，网关返回成功但业务数据为空，结果待核实（未重复发送）")
                }
                SignReceipt.UNCONFIRMED -> {
                    logCoinFailure("淘金币签到未确认: " + (if (resp.length > 80) resp.substring(0, 80) else resp))
                }
            }
        } catch (e: Throwable) {
            logCoinError("淘金币签到异常: ${e.message}")
        }
    }

    private suspend fun queryAndExecuteTasks(): Boolean {
        try {
            val reqTown = JSONObject().apply {
                put("sceneId", "2141")
                put("from", "tmnc")
                put("bizCode", "taoCoin")
                put("subBizCode", "town")
                put("extendParams", "{}")
                val asac = latestAsac
                if (asac.isNotEmpty()) put("asac", asac)
            }
            var resp = ""
            var primaryRetCode: String? = null
            var data: JSONObject? = null
            var model: List<JSONObject> = emptyList()
            var primaryStatus = ""
            var fallbackStatus = ""
            TaskTurnGate.withTurn("coin") {
                resp = RequestManager.requestString("mtop.coingame.town.task2", reqTown.toString(), version = "1.0", needEcode = true)
                primaryRetCode = RequestManager.lastResponseRetCode()
                data = try { JSONObject(resp).optJSONObject("data") } catch (_: Throwable) { null }
                model = modelList(data)
                primaryStatus = CoinResponseDiagnostics.describe(resp, model.size, primaryRetCode)
                logCoin("任务列表查询 task2 响应状态：$primaryStatus")

                if (model.isEmpty() && !RequestManager.isCircuitOpen()) {
                    val reqFallback = JSONObject().apply {
                        put("sceneId", "2141")
                        put("from", "page")
                        val asac = latestAsac
                        if (asac.isNotEmpty()) put("asac", asac)
                    }
                    resp = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", reqFallback.toString(), version = "1.0", needEcode = true)
                    val fallbackRetCode = RequestManager.lastResponseRetCode()
                    data = try { JSONObject(resp).optJSONObject("data") } catch (_: Throwable) { null }
                    model = modelList(data)
                    fallbackStatus = CoinResponseDiagnostics.describe(resp, model.size, fallbackRetCode)
                    logCoin("任务列表备用查询响应状态：$fallbackStatus")
                }
            }

            if (model.isEmpty()) {
                if (primaryStatus == "列表为空" || fallbackStatus == "列表为空") {
                    logCoin("淘金币任务列表为空，本轮没有可执行任务")
                    return true
                }
                logCoinError("淘金币任务列表查询失败或为空")
                return false
            }

            val totalTasks = model.size
            logCoin("📋 淘金币任务面板: 发现 $totalTasks 个任务项:")
            for ((idx, t) in model.withIndex()) {
                val id = t.optString("id")
                val assets = t.optJSONObject("assets") ?: JSONObject()
                val title = assets.optString("title", assets.optString("desc", "任务$id"))
                val type = t.optString("taskType", "")
                val progress = t.optJSONObject("progress")
                val times = progress?.optInt("times", 0) ?: 0
                val maxTimes = progress?.optInt("maxTimes", 1) ?: 1
                val isDone = times >= maxTimes
                val statStr = if (isDone) "已完成($times/$maxTimes)" else "待执行($times/$maxTimes)"
                logCoin("  [${idx + 1}/$totalTasks] $title | id=$id | taskType=$type | 进度: $statStr")
            }

            val planAwards = ArrayList<JSONObject>()
            val planBrowse = ArrayList<JSONObject>()
            var doneCount = 0
            var filteredCount = 0
            var unknownCount = 0
            val todaySkippedTitles = mutableListOf<String>()
            val todayExtCallbackTitles = mutableListOf<String>()
            val todayCloudsailTitles = mutableListOf<String>()
            val panelRewardSamples = mutableListOf<CoinDowngradeGuard.PanelRewardSample>()
            val jumpMode = JumpExecutionMode.fromCode(BaseModel.jumpExecutionMode.value)
            val quickReturn = BaseModel.externalCallbackQuickReturn.value
            val policySwitches = TaskAdmissionPolicy.Switches(
                allowBrowseSystem = browseMaster.value && browseSystemBrowse.value,
                allowBrowseItem = browseMaster.value && browseTaskBrowse.value,
                allowJump = browseMaster.value && browseTaskJump.value,
                allowShare = browseMaster.value && browseSystemShare.value,
                allowExternalApp = browseMaster.value && browseTaskExternal.value,
                allowGame = browseMaster.value && browseSystemCustomize.value,
                allowSign = coinDailyVisit.value
            )

            for (t in model) {
                val id = t.optString("id")
                val assets = t.optJSONObject("assets") ?: JSONObject()
                val title = assets.optString("title", assets.optString("desc", id))
                val desc = assets.optString("desc", "")
                val status = t.optString("status", "")
                val type = t.optString("taskType", "")

                // 待领奖判定：必须是明确处于可领奖状态，且非自动发奖(autoAward)的任务
                val isAutoAward = t.optBoolean("autoAward", false) ||
                        t.optJSONObject("taskParams")?.optBoolean("autoAward", false) == true ||
                        t.optJSONObject("taskParams")?.optString("autoAward", "") == "true"

                if (!isAutoAward && ("CAN_AWARD" == status || "WAIT_AWARD" == status)) {
                    planAwards.add(t)
                }

                // 浏览/执行任务判定
                val assetsMode = t.optString("assetsMode", "")
                if (type == "system_task_process_new" || assetsMode == "LINKED" || id == "89233") {
                    // 今日累计奖励里程碑 (5/10/20 任务对应 30/50/100 淘金币)，交由 checkAndClaimBonus 处理，绝不可当作普通浏览任务去 trigger
                    continue
                }

                val progress = t.optJSONObject("progress")
                val times = progress?.optInt("times", 0) ?: 0
                val maxTimes = progress?.optInt("maxTimes", 1) ?: 1
                if (times >= maxTimes) {
                    doneCount++
                    continue
                }
                val action = assets.optString("action", "")
                val actionType = assets.optString("actionType", "")
                val assetsType = assets.optString("type", "")
                val androidAppName = assets.optJSONObject("extra")?.optString("androidAppName", "") ?: ""
                val proto = JumpTaskPolicy.classify(type, actionType, action, title, androidAppName, assetsType)
                if (proto == JumpProtocol.CLOUDSAIL_SECURITY_AD && !browseCloudsailAd.value) {
                    todayCloudsailTitles.add(title)
                    filteredCount++
                    continue
                }
                RewardReceiptExtractor.extractConfiguredFromTaskJson(t.toString(), "淘金币")?.let { cfg ->
                    cfg.numericAmount?.let { amt ->
                        panelRewardSamples.add(CoinDowngradeGuard.PanelRewardSample(id, title, amt, cfg.unit))
                    }
                }
                val isExtCb = proto == JumpProtocol.EXTERNAL_CALLBACK_SWITCH
                val useFakeForTask = JumpTaskPolicy.shouldUseFakeJump(proto, jumpMode, quickReturn, title, desc)
                if (Status.hasFlagToday("coin::ext_callback::$id") && useFakeForTask) {
                    todayExtCallbackTitles.add(title)
                    filteredCount++
                    continue
                }
                if (Status.hasFlagToday("coin::reject::$id")) {
                    if (isExtCb) {
                        if (useFakeForTask) {
                            todayExtCallbackTitles.add(title)
                            filteredCount++
                            continue
                        }
                    } else {
                        todaySkippedTitles.add(title)
                        filteredCount++
                        continue
                    }
                }
                val decision = TaskAdmissionPolicy.evaluate(
                    TaskAdmissionPolicy.Descriptor(
                        id = id,
                        title = title,
                        desc = desc,
                        taskType = type,
                        actionType = actionType,
                        action = action,
                        assetsMode = assetsMode,
                        androidAppName = androidAppName
                    ),
                    policySwitches
                )
                when (decision.verdict) {
                    TaskAdmissionPolicy.Verdict.ALLOW -> {
                        t.put("__title", title)
                        t.put("__remain", maxTimes - times)
                        planBrowse.add(t)
                    }
                    TaskAdmissionPolicy.Verdict.SKIP_FILTERED -> {
                        filteredCount++
                        logCoin("淘金币任务[$title] 跳过：${decision.reason}")
                    }
                    TaskAdmissionPolicy.Verdict.SKIP_UNKNOWN -> {
                        unknownCount++
                        logCoin("❓ 未知淘金币任务[$title] 已保守跳过 | id=$id | taskType=$type | actionType=$actionType | assetsMode=$assetsMode")
                    }
                }
            }

            if (todayCloudsailTitles.isNotEmpty()) {
                logCoin("🛡️ 淘金币高风控广告任务已跳过(${todayCloudsailTitles.size}项，cloudsail/coinSecurity 默认保号跳过)：${todayCloudsailTitles.joinToString("、")}")
            }
            if (todayExtCallbackTitles.isNotEmpty()) {
                logCoin("ℹ️ 淘金币外部App跳转跳过(${todayExtCallbackTitles.size}项，需对方App端外回调，当前为虚假跳转不切出)：${todayExtCallbackTitles.joinToString("、")}")
            }
            if (todaySkippedTitles.isNotEmpty()) {
                logCoin("ℹ️ 淘金币今日已跳过(${todaySkippedTitles.size}项，服务端来源限制)：${todaySkippedTitles.joinToString("、")}")
            }
            logCoin("📋 淘金币盘点汇总: 总计 ${model.size} | 已完成 $doneCount | 待领奖 ${planAwards.size} | 将执行 ${planBrowse.size} | 过滤跳过 $filteredCount | 未知跳过 $unknownCount")

            // 1. 优先领取已就绪的普通任务奖励
            if (coinAward.value && planAwards.isNotEmpty()) {
                TaskTurnGate.withTurn("coin") {
                    for (t in planAwards) {
                        if (RequestManager.isCircuitOpen()) break
                        doAward(t)
                    }
                }
            }

            // 1.5 直接读取累计奖励（89233）当前已完成计数与未领档位（5/10/20）：
            // 若此时已完成数已达到某未领档位，立即领取；执行浏览任务期间每确认推进 1 次即递增计数，跨档即领。
            val bonusState = CoinBonusCounter.extractState(model)
            var liveCompletedCount = bonusState.completedCount
            var pendingBonusThresholds = bonusState.unclaimedThresholds
            if (bonusState.hasBonusItem) {
                logCoin("📊 淘金币累计任务计数：当前已完成 $liveCompletedCount 项，未领档位 $pendingBonusThresholds")
                if ((coinBonus.value || coinAward.value) &&
                    !RequestManager.isCircuitOpen() &&
                    CoinBonusCounter.shouldTriggerBonusCheck(liveCompletedCount, pendingBonusThresholds)
                ) {
                    TaskTurnGate.withTurn("coin") {
                        logCoin("🎯 当前已完成计数($liveCompletedCount)已达未领档位，立即领取累计奖励")
                        checkAndClaimBonus(preloadedModel = model)
                    }
                    pendingBonusThresholds = CoinBonusCounter.remainingAfterCheck(liveCompletedCount, pendingBonusThresholds)
                }
            }

            if (Status.hasFlagToday("coin::downgrade_paused")) {
                logCoinWarn("🛑 今日已触发「1金币」降权保护，已暂停淘金币浏览/跳转任务（建议停跑养号 3-7 天）")
                return true
            }
            CoinDowngradeGuard.detectPanelDowngrade(panelRewardSamples)?.let { reason ->
                Status.setFlagToday("coin::downgrade_paused")
                logCoinWarn("🛑 疑似触发淘金币「1金币」风控降权：$reason，已自动暂停今日浏览与跳转任务以保号！")
                return true
            }

            // 2. 执行待浏览任务；端外强回调真跳转排到本轮最后，避免切出影响前面静默任务。
            val (deferredExternalTasks, silentTasks) = planBrowse.partition { item ->
                val itemAssets = item.optJSONObject("assets") ?: JSONObject()
                val itemTitle = item.optString("__title", itemAssets.optString("title", item.optString("id")))
                val itemDesc = itemAssets.optString("desc", "")
                val itemType = item.optString("taskType", "")
                val itemAction = itemAssets.optString("action", "")
                val itemActionType = itemAssets.optString("actionType", "")
                val itemAndroidApp = itemAssets.optJSONObject("extra")?.optString("androidAppName", "") ?: ""
                val itemProto = JumpTaskPolicy.classify(itemType, itemActionType, itemAction, itemTitle, itemAndroidApp)
                JumpTaskPolicy.shouldDeferToEndOfRound(itemProto, jumpMode, quickReturn, itemTitle, itemDesc)
            }
            if (deferredExternalTasks.isNotEmpty()) {
                logCoin("⚡ 已将 ${deferredExternalTasks.size} 项端外快闪跳转排至本轮最后执行，避免影响静默任务")
            }
            val orderedBrowse = silentTasks + deferredExternalTasks
            for (t in orderedBrowse) {
                if (Status.hasFlagToday("coin::downgrade_paused")) break
                if (RequestManager.isCircuitOpen()) {
                    if (RequestManager.isNetworkPaused()) {
                        logCoin("⏸️ 检测到断网暂停信号，提前结束本轮淘金币任务")
                    }
                    break
                }
                TaskTurnGate.withTurn("coin") {
                    execOneBrowseTask(t, onTaskProgressed = {
                        liveCompletedCount++
                        if ((coinBonus.value || coinAward.value) &&
                            !RequestManager.isCircuitOpen() &&
                            CoinBonusCounter.shouldTriggerBonusCheck(liveCompletedCount, pendingBonusThresholds)
                        ) {
                            logCoin("🎯 累计完成计数达到 $liveCompletedCount（跨过未领档位），立即复查领取累计奖励")
                            checkAndClaimBonus()
                            pendingBonusThresholds = CoinBonusCounter.remainingAfterCheck(liveCompletedCount, pendingBonusThresholds)
                        }
                    })
                }
            }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            logCoinError("解析任务列表异常: ${t.message}")
            return false
        }
    }

    /** mtop 的 ret 恒为 SUCCESS::调用成功，业务成败只能看 data.errorCode */
    private fun isBizSuccess(res: String): Boolean {
        return BusinessReceipt.isConfirmed(res)
    }

    /** queryItem 的 model 可能是数组(2141)也可能是对象(5365)，统一成列表 */
    private fun modelList(data: JSONObject?): List<JSONObject> {
        if (data == null) return emptyList()
        data.optJSONArray("model")?.let { arr ->
            val out = ArrayList<JSONObject>(arr.length())
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(it) }
            return out
        }
        data.optJSONObject("model")?.let { return listOf(it) }
        return emptyList()
    }

    private fun queryItemModel(data: JSONObject?, deliveryId: String): JSONObject? {
        val models = modelList(data)
        return models.firstOrNull { item ->
            val params = item.optJSONObject("taskParams")
            params?.optString("deliveryId", item.optString("id", "")) == deliveryId ||
                    item.optString("id", "") == deliveryId
        } ?: models.firstOrNull()
    }

    private fun mergeTaskParams(base: JSONObject, refreshed: JSONObject): JSONObject {
        val merged = JSONObject(base.toString())
        val keys = refreshed.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            merged.put(key, refreshed.opt(key))
        }
        return merged
    }

    private fun isTaskTypeEnabled(type: String): Boolean {
        return when (type) {
            "system_task_browse" -> browseSystemBrowse.value
            "task_browse" -> browseTaskBrowse.value
            "task_jump", "system_task_open", "task_open" -> browseTaskJump.value
            "system_task_share", "task_share" -> browseSystemShare.value
            "system_task_customize", "task_customize" -> browseSystemCustomize.value
            else -> true
        }
    }

    /** 仅用于结算前展示任务配置中的期望奖励，不代表实际到账。 */
    private fun extractConfiguredCoinReward(taskItem: JSONObject): String {
        val itemRewards = taskItem.optJSONArray("rewards")
        if (itemRewards != null) {
            for (i in 0 until itemRewards.length()) {
                val result = itemRewards.optJSONObject(i)?.optJSONObject("result") ?: continue
                val unit = result.optString("unit", "淘金币").ifEmpty { "淘金币" }
                val count = result.optString("displayMaxCount", "")
                    .ifEmpty { result.optString("maxCount", "") }
                    .ifEmpty { result.optString("amount", "") }
                if (count.isNotEmpty() && count != "0") return "$count $unit"
            }
        }
        val assets = taskItem.optJSONObject("assets") ?: return ""
        return assets.optString("awardText", "").ifEmpty { assets.optString("subTitle", "") }
    }

    private suspend fun doAward(t: JSONObject) {
        try {
            val id = t.optString("id")
            val key = "coin::award::$id"
            if (Status.hasFlagToday(key)) return

            val params = t.optJSONObject("taskParams") ?: JSONObject()
            val isAutoAward = t.optBoolean("autoAward", false) ||
                    params.optBoolean("autoAward", false) ||
                    params.optString("autoAward", "") == "true"
            if (isAutoAward) {
                return
            }

            val req = JSONObject().apply {
                put("activityId", params.optString("activityId", "100089"))
                put("deliveryId", id)
                put("implId", params.optString("implId", ""))
                put("sceneId", params.optString("sceneId", "2141"))
                put("awardIndex", params.optString("awardIndex", "1"))
                put("asac", latestAsac)
                put("bizCode", "taoCoin")
                put("subBizCode", "town")
            }
            if (RequestManager.isCircuitOpen()) return
            val account = UserMap.currentUid.orEmpty()
            val journal = ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
            if (account.isBlank() || journal == null) {
                logCoinFailure("淘金币领奖无法创建待核实记录，未发送请求")
                return
            }
            val scene = req.optString("sceneId")
            val awardKey = "$id:${req.optString("awardIndex")}"
            val res = journal.submitOnce(account, "coin-award", scene, awardKey) {
                RequestManager.requestString("mtop.taobao.pentaprism.scene.award", req.toString(), version = "1.0", needEcode = true)
            } ?: run {
                logCoinFailure("淘金币领奖[$id] 存在待核实记录或存储不可用，未重复发送")
                return
            }
            if (res.isBlank() && RequestManager.wasLastRequestUnsentNetworkError()) {
                journal.resolveForActiveRun(account, "coin-award", scene, awardKey)
                logCoinFailure("淘金币领奖[$id] 网络不可用(${RequestManager.lastResponseRetCode()})，请求未发出")
                return
            }
            val aJson = try { JSONObject(res) } catch (_: Throwable) { null }
            val aData = aJson?.optJSONObject("data")
            val aEc = aData?.optString("errorCode", "") ?: ""
            val aMsg = aData?.optString("errorMsg", "") ?: ""
            val aRepeat = aEc.contains("repeat", true) || aMsg.contains("repeat", true) || res.contains("AWARD_REPEAT") || aMsg.contains("all awards have been sent", true)

            when {
                aRepeat -> {
                    Status.setFlagToday(key)
                    journal.resolveForActiveRun(account, "coin-award", scene, awardKey)
                    logCoin("ℹ️ 淘金币任务[$id] 奖励今日已全部领取过(无需重复领取)")
                }
                isBizSuccess(res) -> {
                    Status.setFlagToday(key)
                    journal.resolveForActiveRun(account, "coin-award", scene, awardKey)
                    val expected = RewardReceiptExtractor.extractConfiguredFromTaskJson(t.toString(), "淘金币")
                    val settled = RewardReceiptExtractor.extractSettledFromResponse(res, id, "淘金币")
                    settled?.numericAmount?.let { sessionConfirmedCoins += it }
                    logCoin("✅ 淘金币领奖请求成功: $id，${RewardReceiptExtractor.formatSettlementTail(settled, expected)}")
                }
                res.contains("only_auto_award_allowed") -> {
                    Status.setFlagToday(key)
                    logCoin("ℹ️ 淘金币任务[$id] 为自动发放类，跳过手动领取")
                }
                res.contains("task_not_complete") -> {
                    Status.setFlagToday(key)
                    logCoinFailure("⚠️ 淘金币任务[$id] 任务未完成，领奖被拒，当日不再重试")
                }
                res.contains("param_invalid") -> {
                    logCoinError("❌ 淘金币任务[$id] 领奖参数错误: ${res.take(120)}")
                }
                else -> {
                    logCoinFailure("淘金币领奖未成功: $id -> ${res.take(120)}")
                }
            }
            delay(600L)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logCoinError("淘金币领奖异常: ${e.message}")
        }
    }

    internal suspend fun runSelectedBrowse(raw: String, sessionValid: () -> Boolean) {
        runSelectedTask(raw, isJumpSelected = false, sessionValid = sessionValid)
    }

    internal suspend fun runSelectedTask(raw: String, isJumpSelected: Boolean, sessionValid: () -> Boolean) {
        failures = TaskFailureSummary()
        check(sessionValid()) { "淘宝账号已变化，请重新查询" }
        val task = JSONObject(raw)
        val title = task.optJSONObject("assets")?.optString("title", "").orEmpty()
        val progress = task.optJSONObject("progress") ?: error("任务进度不可用")
        val id = task.optString("id", "")
        check(id.isNotBlank()) { "任务条目标识不可用，请重新查询" }
        check(!Status.hasFlagToday("coin::reject::$id") && !Status.hasFlagToday("coin::browse::$id::0")) { "任务已处理或处于保护状态，请先核对淘宝进度" }
        task.put("__title", title)
        task.put("__remain", progress.optInt("maxTimes", 0) - progress.optInt("times", 0))
        execOneBrowseTask(task, sessionValid = sessionValid, bypassJumpGate = isJumpSelected)
        failures.throwIfFailed()
    }

    private suspend fun execOneBrowseTask(
        t: JSONObject,
        sessionValid: () -> Boolean = { true },
        bypassJumpGate: Boolean = false,
        onTaskProgressed: (suspend () -> Unit)? = null
    ) {
        if (!sessionValid()) { logCoinFailure("淘宝账号已变化，未执行所选任务"); return }
        val id = t.optString("id")
        val title = t.optString("__title", id)
        val remain = t.optInt("__remain", 1)

        val initialParams = t.optJSONObject("taskParams") ?: JSONObject()
        var currentParams = JSONObject(initialParams.toString())
        val deliveryId = initialParams.optString("deliveryId", id)
        var curImplId = initialParams.optString("implId", "")
        var curFromToken = initialParams.optString("fromToken", "")
        val activityId = initialParams.optString("activityId", "100089")
        val taskType = t.optString("taskType", "")
        val action = t.optJSONObject("assets")?.optString("action", "") ?: ""
        // 每日来访类没有可沉浸浏览的页面，按服务端配置的停留秒数模拟，缺省 4 秒
        val configuredStaySec = t.optJSONObject("assets")?.optJSONObject("extra")
            ?.optString("browseTime", "")?.toIntOrNull()?.coerceIn(2, 30) ?: 4

        // 动态场景 sceneId 提取：优先从 action URL 提取，其次取 initialParams，再次取 t.sceneId，最后默认 "2141"
        val actionSceneId = Regex("""[?&]sceneId=([0-9]+)""").find(action)?.groupValues?.get(1)
        val sceneId = actionSceneId?.ifEmpty { null }
            ?: initialParams.optString("sceneId", "").ifEmpty { null }
            ?: t.optString("sceneId", "").ifEmpty { "2141" }

        val pendingAccount = UserMap.currentUid.orEmpty()
        val pendingJournal = try {
            ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
        } catch (_: Throwable) { null }
        if (pendingAccount.isBlank() || pendingJournal == null) {
            logCoinFailure("任务[$title] 账号或待核实记录不可用，停止写入")
            return
        }
        if (pendingJournal.isPending(pendingAccount, "coin", sceneId, deliveryId)) {
            if (!sessionValid()) { logCoinFailure("淘宝账号已变化，停止复查"); return }
            val review = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", JSONObject().apply {
                put("sceneId", sceneId)
                put("from", "page")
            }.toString(), version = "1.0", needEcode = true)
            val verdict = CoinProgressReview.classify(review, deliveryId, null)
            if (verdict == CoinProgressReview.Result.COMPLETE &&
                pendingJournal.resolveForActiveRun(pendingAccount, "coin", sceneId, deliveryId)) {
                logCoin("任务[$title] 服务端确认已完成，已解除待核实状态")
                // 确认已完成 = 本次结算确实入账过，按完成处理而不是"跳过"
                return
            }
            if (verdict == CoinProgressReview.Result.COMPLETE) {
                // 服务端已确认完成，但当前运行上下文无法安全清除标记：按完成处理，避免重复提交
                logCoin("任务[$title] 服务端确认已完成（标记暂未解除，按完成处理）")
                return
            }
            logCoinFailure("任务[$title] 上次结算待核实，停止重复提交")
            return
        }
        // 动态解析 originQueryId
        val originQueryId = Regex("""[?&]originQueryId=([a-zA-Z0-9]+)""").find(action)?.groupValues?.get(1)
            ?: initialParams.optString("originQueryId", "").ifEmpty { t.optString("originQueryId", "") }

        // 若 initialParams 缺少 fromToken 或 implId，尝试从 action URL 提取
        if (curFromToken.isEmpty()) {
            curFromToken = Regex("""[?&]fromToken=([^&]+)""").find(action)?.groupValues?.get(1) ?: ""
        }
        if (curImplId.isEmpty()) {
            curImplId = Regex("""[?&]implId=([^&]+)""").find(action)?.groupValues?.get(1) ?: ""
        }

        // 过滤直接购物下单交易任务，防止误触发风控
        // 铁律 5：统一走 TradeTaskFilter，严禁使用裸 "支付" / "买" 单字宽泛匹配
        //（否则会误杀「去支付宝红包抢现金」「买卖闲置」等阿里生态/内容类任务）
        if (TradeTaskFilter.isTradeTask(
                taskType = taskType,
                actionType = t.optJSONObject("assets")?.optString("actionType", "") ?: "",
                action = action,
                title = title,
                desc = t.optJSONObject("assets")?.optString("desc", "") ?: "",
                assetsMode = t.optString("assetsMode", "")
            )
        ) {
            val why = TradeTaskFilter.describeMatch(
                taskType = taskType,
                action = action,
                title = title,
                desc = t.optJSONObject("assets")?.optString("desc", "") ?: "",
                assetsMode = t.optString("assetsMode", "")
            )
            logCoin("跳过交易/下单类任务: [$title] ($why)")
            return
        }

        // 识别端内商品点击交互类任务 (如 "点击3个商品立得"，此类任务非纯浏览，无法通过通用心跳完成)
        // 铁律 8：统一走 InteractiveTaskFilter
        val assetsMode = t.optString("assetsMode", "")
        val desc = t.optJSONObject("assets")?.optString("desc", "") ?: ""
        if (InteractiveTaskFilter.isInteractiveTask(
                taskType = taskType,
                actionType = t.optJSONObject("assets")?.optString("actionType", "") ?: "",
                action = action,
                title = title,
                desc = desc,
                assetsMode = assetsMode
            )
        ) {
            val why = InteractiveTaskFilter.describeMatch(
                actionType = t.optJSONObject("assets")?.optString("actionType", "") ?: "",
                action = action,
                title = title,
                desc = desc,
                assetsMode = assetsMode
            )
            logCoin("淘金币任务[$title] 为端内交互型任务($why)，自动跳过以规避风控")
            return
        }

        val extraObj = t.optJSONObject("assets")?.optJSONObject("extra")
        val actionType = t.optJSONObject("assets")?.optString("actionType", "") ?: ""
        val assetsType = t.optJSONObject("assets")?.optString("type", "") ?: ""
        val androidAppName = extraObj?.optString("androidAppName", "") ?: ""
        val jumpMode = JumpExecutionMode.fromCode(BaseModel.jumpExecutionMode.value)
        val quickReturn = BaseModel.externalCallbackQuickReturn.value
        val protocol = JumpTaskPolicy.classify(
            taskType = taskType,
            actionType = actionType,
            action = action,
            title = title,
            androidAppName = androidAppName,
            assetsType = assetsType
        )
        if (protocol == JumpProtocol.CLOUDSAIL_SECURITY_AD && !bypassJumpGate && !browseCloudsailAd.value) {
            logCoin("🛡️ 淘金币任务[$title] 属于高风控 cloudsail/coinSecurity 广告任务，已默认跳过保号")
            return
        }
        val isCloudsail = protocol == JumpProtocol.CLOUDSAIL_SECURITY_AD
        val useFakeJump = JumpTaskPolicy.shouldUseFakeJump(protocol, jumpMode, quickReturn, title, desc)
        val isQuickFlash = !useFakeJump && JumpTaskPolicy.shouldUseQuickFlashRealJump(protocol, quickReturn, title, desc)
        val stayMs = JumpTaskPolicy.stayDurationMs(protocol, useFakeJump, quickReturn, title, desc)
        val isExternalCallback = protocol == JumpProtocol.EXTERNAL_CALLBACK_SWITCH
        val isThirdPartyApp = protocol == JumpProtocol.EXTERNAL_CALLBACK_SWITCH ||
                protocol == JumpProtocol.XIANYU_LANDING_JUMP ||
                action.startsWith("taobaolite://") ||
                action.startsWith("sinaweibo://")

        if (isExternalCallback) {
            if (!bypassJumpGate && JumpTaskPolicy.shouldSkip(protocol, jumpMode)) {
                logCoin("ℹ️ 淘金币任务[$title] 需第三方App端外回调，已按「${jumpMode.label}」策略跳过")
                return
            }
            if (!bypassJumpGate && !browseTaskExternal.value) {
                logCoin("淘金币任务[$title] 为第三方外部App跳转类(快手/头条/菜鸟/闲鱼/百度等)，已由设置关闭 (跳过)")
                return
            }
        }

        val isJump = protocol != JumpProtocol.IMMERSIVE_BROWSE &&
            protocol != JumpProtocol.CLOUDSAIL_SECURITY_AD &&
            taskType != "system_task_sign"

        if ((isJump || isCloudsail) && !isExternalCallback && !bypassJumpGate && !browseTaskJump.value) {
            logCoin("淘金币任务[$title] 为端内跳转类，已由设置关闭 (跳过)")
            return
        }

        val maxPerRun = when {
            isCloudsail -> 2
            isJump -> 3
            else -> 3
        }
        val runs = Math.min(remain, maxPerRun)
        val maxTimes: Int? = t.optJSONObject("progress")?.let { p ->
            if (p.has("maxTimes")) p.optInt("maxTimes", -1).takeIf { it > 0 } else null
        }
        var confirmedTimes: Int? = t.optJSONObject("progress")?.let { p ->
            if (p.has("times")) p.optInt("times", -1).takeIf { it >= 0 } else null
        }
        val baseTimes = confirmedTimes ?: 0
        var ranAnyRound = false

        for (r in 0 until runs) {
            if (!sessionValid()) { logCoinFailure("淘宝账号已变化，停止后续轮次"); break }
            val serverRound = baseTimes + r
            val pendingRound = CoinLogFormatting.pendingRoundIndex(baseTimes, r)
            val runKey = CoinLogFormatting.browseRunKey(id, baseTimes, r)
            val pendingKey = "coin::review_pending::$id::$pendingRound"
            if (Status.hasFlagToday(pendingKey)) {
                logCoinFailure("任务[$title] 此前结算已提交，但服务端进度尚未确认；为避免重复提交，本轮不再执行")
                break
            }
            if (isExternalCallback && useFakeJump && Status.hasFlagToday("coin::ext_callback::$id")) {
                logCoin("ℹ️ 淘金币外部跳转[$title] 需对方App端外回调（当前虚假跳转不切出），本次跳过")
                break
            }
            if (!isExternalCallback && Status.hasFlagToday("coin::reject::$id")) {
                logCoin("ℹ️ 淘金币任务[$title] 今日已标记跳过，不再重试")
                break
            }
            if (Status.hasFlagToday(runKey)) continue
            ranAnyRound = true

            try {
                val originQueryId = Regex("""originQueryId=([a-zA-Z0-9]+)""").find(action)?.groupValues?.get(1)
                    ?: initialParams.optString("originQueryId", "").ifEmpty { t.optString("originQueryId", "") }
                val qItemReq = JSONObject().apply {
                    put("deliveryId", deliveryId)
                    put("hd_from_id", activityId)
                    put("implId", curImplId)
                    put("fromToken", curFromToken)
                    put("sceneId", sceneId)
                    put("from", "page")
                    if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
                    put("isReportExposure", "true")
                }
                var beforeProgress: Int? = confirmedTimes

                if (protocol == JumpProtocol.WANGZHUAN_VIDEO) {
                    if (!sessionValid()) { logCoinFailure("淘宝账号已变化，停止任务"); break }
                    val fetchReq = JumpTaskPolicy.buildWangzhuanRequest(
                        ability = "task-undertake-fetch",
                        actionUrl = action,
                        deliveryId = deliveryId,
                        implId = curImplId,
                        fromToken = curFromToken,
                        sceneId = sceneId,
                        activityId = activityId,
                        originQueryId = originQueryId
                    )
                    RequestManager.requestString(
                        "mtop.taobao.content.interaction.gateway.wangzhuan",
                        fetchReq,
                        version = "1.0",
                        needEcode = true
                    )
                    if (RequestManager.isCircuitOpen()) {
                        if (RequestManager.isNetworkPaused()) {
                            logCoin("⏸️ 检测到断网暂停信号，暂不执行[$title]")
                        } else {
                            logCoinFailure("淘金币网赚视频任务[$title] 请求熔断已打开，停止后续步骤")
                        }
                        break
                    }
                    logCoin("🎭 淘金币网赚视频任务[$title] 伪装停留 ${DurationFormatter.format(stayMs)}（前台不切出）...")
                    delay(stayMs)
                    if (!sessionValid()) { logCoinFailure("淘宝账号已变化，停止结算"); break }
                    val finishReq = JumpTaskPolicy.buildWangzhuanRequest(
                        ability = "task-undertake-finish",
                        actionUrl = action,
                        deliveryId = deliveryId,
                        implId = curImplId,
                        fromToken = curFromToken,
                        sceneId = sceneId,
                        activityId = activityId,
                        originQueryId = originQueryId
                    )
                    val finishResp = RequestManager.requestString(
                        "mtop.taobao.content.interaction.gateway.wangzhuan",
                        finishReq,
                        version = "1.0",
                        needEcode = true
                    )
                    val finishOk = isBizSuccess(finishResp)
                    ActivityJumpHelper.recordProtocolAudit(
                        board = "coin",
                        taskTitle = title,
                        target = "wangzhuan://video",
                        stayMs = stayMs,
                        outcome = if (finishOk) "PASS" else "CHECK"
                    )
                    if (finishOk) {
                        Status.setFlagToday(runKey)
                        AsacManager.reportCredentialSuccess()
                        onTaskProgressed?.invoke()
                        val expectedCfg = RewardReceiptExtractor.extractConfiguredFromTaskJson(t.toString(), "淘金币")
                        val settled = RewardReceiptExtractor.extractSettledFromResponse(finishResp, deliveryId, "淘金币")
                        settled?.numericAmount?.let { sessionConfirmedCoins += it }
                        logCoin("✅ 淘金币网赚视频任务[$title] 第${serverRound + 1}次伪装结算成功，${RewardReceiptExtractor.formatSettlementTail(settled, expectedCfg)}")
                    } else if (finishResp.contains("REQUEST_SOURCE_REJECT", ignoreCase = true) ||
                        finishResp.contains("FROM_FILTER_NOT_HIT", ignoreCase = true)
                    ) {
                        Status.setFlagToday("coin::reject::$id")
                        logCoin("ℹ️ 淘金币网赚视频任务[$title] 服务端来源限制，今日跳过")
                        break
                    } else {
                        logCoinFailure("淘金币网赚视频任务[$title] 结算未确认")
                        break
                    }
                    if (r + 1 < runs) TaskDelays.waitBetween(category = false, minimumMs = 8000L)
                    continue
                }

                if (protocol == JumpProtocol.INSTANT_CLICK_JUMP) {
                    logCoin("🎭 淘金币跳转任务[$title] 即点即结伪装中（${DurationFormatter.format(stayMs)}，前台不切出）...")
                    delay(stayMs)
                    ActivityJumpHelper.recordProtocolAudit(
                        board = "coin",
                        taskTitle = title,
                        target = "s.click.taobao.com",
                        stayMs = stayMs,
                        outcome = "PASS"
                    )
                } else {
                    // 1. reportClick (模拟点击激活)
                    val clickReq = JSONObject().apply {
                        put("sceneId", sceneId)
                        put("deliveryId", deliveryId)
                        put("implId", curImplId)
                        put("fromToken", curFromToken)
                        put("from", "page")
                    }
                    if (!sessionValid()) { logCoinFailure("淘宝账号已变化，停止任务"); break }
                    RequestManager.requestString("mtop.taobao.pentaprism.scene.reportClick", clickReq.toString(), version = "1.0", needEcode = true)
                    if (RequestManager.isCircuitOpen()) {
                        if (RequestManager.isNetworkPaused()) {
                            logCoin("⏸️ 检测到断网暂停信号，暂不执行[$title]")
                        } else {
                            logCoinFailure("淘金币任务[$title] 请求熔断已打开，停止后续步骤")
                        }
                        break
                    }

                    // 2. queryItem (官方协议：进入页面打点并获取该轮最新的 implId 与 fromToken)
                    if (!sessionValid()) { logCoinFailure("淘宝账号已变化，停止任务"); break }
                    val qItemResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.queryItem", qItemReq.toString(), version = "1.0", needEcode = true)
                    if (!sessionValid()) { logCoinFailure("淘宝账号已变化，停止处理任务回执"); break }
                    if (qItemResp.isBlank()) {
                        val code = RequestManager.lastResponseRetCode() ?: "空响应"
                        logCoinFailure("淘金币任务[$title] 查询任务项无响应($code)，停止后续心跳和结算")
                        break
                    }
                    val sourceRejected = qItemResp.contains("REQUEST_SOURCE_REJECT", ignoreCase = true)
                    val credentialFailure = AsacManager.isCredentialFailure(qItemResp)
                    if (sourceRejected || credentialFailure) {
                        Status.setFlagToday("coin::reject::$id")
                        if (credentialFailure) {
                            AsacManager.reportCredentialFailure(
                                ApplicationHook.appContext, "coin::$sceneId::$deliveryId", "queryItem: $title"
                            )
                        }
                        logCoinFailure("淘金币任务[$title] 页面凭据被拒，本轮不再发送心跳与结算请求")
                        break
                    }
                    val qItemData = try { JSONObject(qItemResp).optJSONObject("data") } catch (_: Throwable) { null }
                    beforeProgress = CoinProgressReview.baseline(qItemResp, deliveryId) ?: beforeProgress
                    val qItemModel = queryItemModel(qItemData, deliveryId)
                    val qItemParams = qItemModel?.optJSONObject("taskParams")
                    if (qItemParams != null) {
                        currentParams = mergeTaskParams(currentParams, qItemParams)
                        val newImpl = qItemParams.optString("implId", "")
                        val newToken = qItemParams.optString("fromToken", "")
                        if (newImpl.isNotEmpty()) curImplId = newImpl
                        if (newToken.isNotEmpty()) curFromToken = newToken
                    }
                    if (CoinProgressReview.classify(qItemResp, deliveryId, null) == CoinProgressReview.Result.COMPLETE) {
                        Status.setFlagToday("coin::done::$id")
                        logCoin("🎯 淘金币任务[$title] 服务端已确认达成上限")
                        break
                    }

                    // 2.5 仅纯沉浸浏览与每日来访需要发送“开始 trigger”；真实抓包显示跳转类直接进入停留后单次结算。
                    if (JumpTaskPolicy.requiresStartTrigger(protocol) || taskType == "system_task_sign") {
                        val startTrig = JSONObject().apply {
                            put("activityId", activityId)
                            put("hd_from_id", activityId)
                            put("deliveryId", deliveryId)
                            put("implId", curImplId)
                            put("fromToken", curFromToken)
                            put("sceneId", sceneId)
                            put("from", "page")
                            put("asac", latestAsac)
                            put("awardIndex", currentParams.optString("awardIndex", "1"))
                            put("samplingRate", currentParams.optString("samplingRate", "10000"))
                            put("bizCode", "taoCoin")
                            put("subBizCode", "town")
                            if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
                        }
                        if (!sessionValid()) { logCoinFailure("淘宝账号已变化，未发送开始请求"); break }
                        val startResp = RequestManager.requestString(
                            "mtop.taobao.pentaprism.scene.trigger",
                            startTrig.toString(),
                            version = "1.0",
                            needEcode = true
                        )
                        if (!sessionValid()) { logCoinFailure("淘宝账号已变化，停止处理开始回执"); break }
                        if (!isBizSuccess(startResp) && (startResp.contains("REQUEST_SOURCE_REJECT", ignoreCase = true) ||
                                startResp.contains("FROM_FILTER_NOT_HIT", ignoreCase = true))
                        ) {
                            Status.setFlagToday("coin::reject::$id")
                            logCoin("ℹ️ 淘金币任务[$title] 服务端来源限制，今日跳过")
                            break
                        }
                        if (!isBizSuccess(startResp)) {
                            val reason = if (startResp.isBlank()) "无响应(${RequestManager.lastResponseRetCode() ?: "空响应"})" else "未确认"
                            logCoinFailure("淘金币任务[$title] 开始请求$reason，停止后续心跳和结算")
                            break
                        }
                        try {
                            val sModel = JSONObject(startResp).optJSONObject("data")?.optJSONObject("model")
                            val sParams = sModel?.optJSONObject("taskParams")
                            if (sParams != null) {
                                currentParams = mergeTaskParams(currentParams, sParams)
                                sParams.optString("implId", "").takeIf { it.isNotEmpty() }?.let { curImplId = it }
                                sParams.optString("fromToken", "").takeIf { it.isNotEmpty() }?.let { curFromToken = it }
                            }
                        } catch (_: Throwable) {}
                    }

                    if (protocol == JumpProtocol.XIANYU_LANDING_JUMP) {
                        try {
                            RequestManager.requestString(
                                "mtop.taobao.idle.growth.external.action.record",
                                JumpTaskPolicy.buildXianyuActionRecord(action, "taojinbi"),
                                version = "1.0",
                                needEcode = true
                            )
                        } catch (_: Throwable) {}
                    }

                    // 3. 停留与浏览心跳
                    if (isThirdPartyApp) {
                        val landingUrl = initialParams.optString("landingUrl", "")
                            .ifEmpty { initialParams.optJSONObject("extra")?.optString("landingUrl", "") ?: "" }
                            .ifEmpty { t.optJSONObject("assets")?.optJSONObject("extra")?.optString("landingUrl", "") ?: "" }
                        val jumped = ActivityJumpHelper.jumpToExternalApp(
                            resolvedAction = action,
                            landingUrl = landingUrl,
                            stayDurationMs = stayMs,
                            fakeJump = useFakeJump,
                            board = "coin",
                            taskTitle = title,
                            quickFlash = isQuickFlash
                        ) { logCoin(it) }
                        if (!jumped) {
                            if (!useFakeJump && isExternalCallback) {
                                Status.setFlagToday("coin::reject::$id")
                                logCoin("ℹ️ 淘金币跳转任务[$title] 未安装目标App且无可用落地页，今日跳过")
                                break
                            }
                            logCoin("淘金币跳转任务[$title] 页面停留模拟中 (${DurationFormatter.format(stayMs)})...")
                            delay(stayMs)
                        } else {
                            var confirmedByCallback = false
                            val checkAttempts = if (!useFakeJump) 2 else 1
                            for (attempt in 0 until checkAttempts) {
                                if (attempt > 0) delay(1500L)
                                try {
                                    if (!sessionValid()) { logCoinFailure("淘宝账号已变化，停止复查"); break }
                                    val checkResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.queryItem", qItemReq.toString(), version = "1.0", needEcode = true)
                                    val checkData = JSONObject(checkResp).optJSONObject("data")
                                    val checkModel = queryItemModel(checkData, deliveryId)
                                    val checkProg = checkModel?.optJSONObject("progress")
                                    val checkComplete = checkModel?.optBoolean("complete", false) == true ||
                                            checkProg?.optString("status") == "CURRENT_COMPLETE" ||
                                            checkProg?.optBoolean("reachLimit", false) == true
                                    if (checkComplete) {
                                        logCoin("✅ 淘金币任务[$title] 外部跳转已由服务端确认完成，$ACTUAL_CREDIT_NOTICE")
                                        Status.setFlagToday("coin::done::$id")
                                        onTaskProgressed?.invoke()
                                        confirmedByCallback = true
                                        break
                                    }
                                    if (!useFakeJump && attempt + 1 == checkAttempts) {
                                        val sceneReq = JSONObject().apply {
                                            put("sceneId", sceneId)
                                            put("from", "page")
                                        }
                                        val sceneResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", sceneReq.toString(), version = "1.0", needEcode = true)
                                        if (CoinProgressReview.classifyWithListRemoval(sceneResp, deliveryId, beforeProgress ?: 0, maxTimes ?: 1) == CoinProgressReview.Result.COMPLETE) {
                                            logCoin("✅ 淘金币任务[$title] 外部跳转已由服务端确认完成，$ACTUAL_CREDIT_NOTICE")
                                            Status.setFlagToday("coin::done::$id")
                                            onTaskProgressed?.invoke()
                                            confirmedByCallback = true
                                            break
                                        }
                                    }
                                } catch (_: Throwable) {}
                            }
                            if (confirmedByCallback || !sessionValid()) break
                        }
                    } else if (taskType == "system_task_sign") {
                        logCoin("淘金币每日来访任务[$title] 页面停留模拟中 (${configuredStaySec}秒)...")
                        delay(configuredStaySec * 1000L)
                    } else if (isJump && !isCloudsail && !JumpTaskPolicy.isTimedBrowseJump(title, desc)) {
                        if (useFakeJump && FakeJumpCoordinator.isDispatchableExternalScheme(action)) {
                            ActivityJumpHelper.simulateFakeJump(
                                resolvedAction = action,
                                stayDurationMs = stayMs,
                                board = "coin",
                                taskTitle = title
                            ) { logCoin(it) }
                        } else {
                            logCoin("🎭 淘金币端内跳转任务[$title] 伪装停留 ${DurationFormatter.format(stayMs)}（前台不切出）...")
                            delay(stayMs)
                            ActivityJumpHelper.recordProtocolAudit(
                                board = "coin",
                                taskTitle = title,
                                target = FakeJumpCoordinator.describeTarget(action, ""),
                                stayMs = stayMs,
                                outcome = "PASS"
                            )
                        }
                    } else {
                        val dwellSec = RandomUtil.nextInt(16, 20)
                        logCoin("淘金币${if (isCloudsail) "广告" else ""}浏览任务[$title] 沉浸浏览中 (${dwellSec}秒)...")
                        when (BrowseHeartbeat.sendHeartbeatsWithOutcome(
                            durationSec = dwellSec,
                            asac = latestAsac,
                            title = title,
                            bizCode = "coinTown",
                            logger = { logCoin(it) },
                            sessionValid = sessionValid
                        )) {
                            BrowseHeartbeat.HeartbeatOutcome.OK -> Unit
                            BrowseHeartbeat.HeartbeatOutcome.SESSION_CHANGED -> {
                                logCoinFailure("淘宝账号已变化，停止任务")
                                break
                            }
                            BrowseHeartbeat.HeartbeatOutcome.NETWORK_ERROR -> {
                                logCoinFailure("淘金币任务[$title] 浏览心跳遇到网络异常，本轮放弃结算（未加入今日黑名单）")
                                break
                            }
                            BrowseHeartbeat.HeartbeatOutcome.REJECTED -> {
                                Status.setFlagToday("coin::reject::$id")
                                logCoinFailure("淘金币任务[$title] 心跳被拒，放弃结算以规避风控")
                                break
                            }
                        }
                    }
                }

                // A3: 获取期望收益文案
                val expectedConfigured = RewardReceiptExtractor.extractConfiguredFromTaskJson(t.toString(), "淘金币")
                val expectedText = expectedConfigured?.let { "${it.amount} ${it.unit}" }
                    ?: extractConfiguredCoinReward(t).ifEmpty { "淘金币" }
                logCoin("淘金币任务[$title] 第${serverRound + 1}次结算请求已提交 (期望: $expectedText)...")

                // B1: 结算与凭证更新封装为 NonCancellable 原子段
                if (!sessionValid()) { logCoinFailure("淘宝账号已变化，未提交结算"); break }
                var persistentBlocked = false
                var settleSourceLimit = false
                var lastTriggerResp = ""
                val submitStartMs = System.currentTimeMillis()
                val (isSucc, isIdemp, isRej, isLimit, ecMsg) = withContext(NonCancellable) {
                    // 4. trigger (浏览/跳转达标后进行单次结算发奖)
                    val t2 = JSONObject().apply {
                        put("activityId", activityId)
                        put("hd_from_id", activityId)
                        put("deliveryId", deliveryId)
                        put("implId", curImplId)
                        put("fromToken", curFromToken)
                        put("sceneId", sceneId)
                        put("from", "page")
                        put("asac", latestAsac)
                        put("awardIndex", currentParams.optString("awardIndex", "1"))
                        put("samplingRate", currentParams.optString("samplingRate", if (isJump) "10" else "10000"))
                        if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
                        put("bizCode", "taoCoin")
                        put("subBizCode", "town")
                        put("isReportExposure", "true")
                    }
                    // 先保存待复查状态：提交后进程退出或响应丢失时也不能盲目重发。
                    if (!sessionValid() || !pendingJournal.tryBeginCoin(pendingAccount, sceneId, deliveryId, id, pendingRound)) {
                        persistentBlocked = true
                        return@withContext CoinTriggerResult(false, false, false, false, "pending")
                    }
                    if (!sessionValid()) {
                        persistentBlocked = true
                        return@withContext CoinTriggerResult(false, false, false, false, "account_changed")
                    }
                    Status.setFlagToday(pendingKey)
                    val res = RequestManager.requestString("mtop.taobao.pentaprism.scene.trigger", t2.toString(), version = "1.0", needEcode = true)
                    lastTriggerResp = res
                    if (!sessionValid()) {
                        persistentBlocked = true
                        return@withContext CoinTriggerResult(false, false, false, false, "account_changed")
                    }
                    val succ = isBizSuccess(res)
                    val idemp = res.contains("idempotent_error") || res.contains("IDEMPOTENT_SELECT_ERROR")
                    val sourceLimit = res.contains("REQUEST_SOURCE_REJECT", ignoreCase = true) ||
                        res.contains("FROM_FILTER_NOT_HIT", ignoreCase = true)
                    settleSourceLimit = sourceLimit
                    val rej = sourceLimit || res.contains("source_reject") || res.contains("request_auth") || res.contains("task_not_complete")
                    val limit = res.contains("reach_upper_limit") || res.contains("REACH_UPPER_LIMIT")
                    if (succ) {
                        Status.setFlagToday(runKey)
                    }
                    CoinTriggerResult(succ, idemp, rej, limit, if (res.length > 80) res.substring(0, 80) else res)
                }

                if (persistentBlocked) {
                    logCoinFailure(if (ecMsg == "account_changed") "任务[$title] 账号变化，保留待核实记录，请勿重复提交" else "任务[$title] 待核实记录无法创建或已有记录，未发送结算")
                    break
                }
                if (isSucc) {
                    AsacManager.reportCredentialSuccess()
                    var itemReviewResp: String? = null
                    var reviewedModel: JSONObject? = try {
                        queryItemModel(JSONObject(lastTriggerResp).optJSONObject("data"), deliveryId)
                    } catch (_: Throwable) { null }
                    var review = CoinProgressReview.classify(lastTriggerResp, deliveryId, beforeProgress)
                    if (review == CoinProgressReview.Result.UNCONFIRMED) {
                        if (!sessionValid()) { logCoinFailure("淘宝账号已变化，保留待核实记录"); break }
                        val itemReviewReq = JSONObject().apply {
                            put("deliveryId", deliveryId)
                            put("hd_from_id", activityId)
                            put("implId", curImplId)
                            put("fromToken", curFromToken)
                            put("sceneId", sceneId)
                            put("from", "page")
                            if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
                        }
                        val respItem = RequestManager.requestString("mtop.taobao.pentaprism.scene.queryItem", itemReviewReq.toString(), version = "1.0", needEcode = true)
                        itemReviewResp = respItem
                        try {
                            queryItemModel(JSONObject(respItem).optJSONObject("data"), deliveryId)?.let { reviewedModel = it }
                        } catch (_: Throwable) {}
                        review = CoinProgressReview.classify(respItem, deliveryId, beforeProgress)
                    }
                    if (review == CoinProgressReview.Result.UNCONFIRMED) {
                        val reviewReq = JSONObject().apply {
                            put("sceneId", sceneId)
                            put("from", "page")
                        }
                        if (!sessionValid()) { logCoinFailure("淘宝账号已变化，保留待核实记录"); break }
                        val reviewResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", reviewReq.toString(), version = "1.0", needEcode = true)
                        if (!sessionValid()) { logCoinFailure("淘宝账号已变化，保留待核实记录"); break }
                        try {
                            queryItemModel(JSONObject(reviewResp).optJSONObject("data"), deliveryId)?.let { reviewedModel = it }
                        } catch (_: Throwable) {}
                        review = CoinProgressReview.classifyWithListRemoval(reviewResp, deliveryId, beforeProgress, maxTimes)
                    }
                    val evidenceSaved = SettlementEvidenceStore.recordForActiveRun(
                        ApplicationHook.appContext?.filesDir, pendingAccount, "coin", sceneId, deliveryId, true,
                        review != CoinProgressReview.Result.UNCONFIRMED, System.currentTimeMillis()) {
                        ApplicationHook.classLoader?.let { com.mangi.taotaosign.hook.AccountProbe.consistentUser(it) }
                    }
                    if (!evidenceSaved) logCoin("⚠️ 结算证据未保存，到账与历史状态请在淘宝明细核对")
                    val readyAwardModel = reviewedModel?.takeIf { m ->
                        val st = m.optString("status", "")
                        val auto = m.optBoolean("autoAward", false) ||
                            m.optJSONObject("taskParams")?.optBoolean("autoAward", false) == true ||
                            m.optJSONObject("taskParams")?.optString("autoAward", "") == "true"
                        !auto && (st == "CAN_AWARD" || st == "WAIT_AWARD")
                    }
                    val settled = RewardReceiptExtractor.extractSettledFromResponse(lastTriggerResp, deliveryId, "淘金币", 0L)
                        ?: itemReviewResp?.let {
                            RewardReceiptExtractor.extractSettledFromResponse(it, deliveryId, "淘金币", submitStartMs)
                        }
                    val rewardTail = RewardReceiptExtractor.formatSettlementTail(settled, expectedConfigured)
                    if (settled?.isConfirmedSent == true) {
                        settled.numericAmount?.let { sessionConfirmedCoins += it }
                    }
                    var trippedDowngrade = false
                    if (CoinDowngradeGuard.isSettledOneCoin(settled)) {
                        downgradedCoinHits++
                        if (CoinDowngradeGuard.shouldTripOnSettlement(downgradedCoinHits, expectedConfigured, settled)) {
                            Status.setFlagToday("coin::downgrade_paused")
                            trippedDowngrade = true
                        }
                    }
                    when (review) {
                        CoinProgressReview.Result.COMPLETE -> {
                            Status.setFlagToday("coin::done::$id")
                            if (pendingJournal.resolveForActiveRun(pendingAccount, "coin", sceneId, deliveryId)) Status.removeFlagToday(pendingKey)
                            else logCoinFailure("任务[$title] 已复查但待核实记录无法解除")
                            if (readyAwardModel != null && coinAward.value) {
                                doAward(readyAwardModel)
                            }
                            logCoin("🎯 淘金币任务[$title] 服务端复查确认已达上限；$rewardTail")
                            onTaskProgressed?.invoke()
                            if (trippedDowngrade) {
                                logCoinWarn("🛑 检测到淘金币实际到账仅 +1 淘金币（疑似风控降权），已自动熔断暂停今日淘金币浏览与跳转任务以保护账号！")
                            }
                            break
                        }
                        CoinProgressReview.Result.ADVANCED -> {
                            val nextTimes = reviewedModel?.optJSONObject("progress")?.optInt("times", -1)
                                ?.takeIf { it >= 0 } ?: ((beforeProgress ?: 0) + 1)
                            confirmedTimes = nextTimes
                            reviewedModel?.optJSONObject("taskParams")?.let { nextParams ->
                                currentParams = mergeTaskParams(currentParams, nextParams)
                                nextParams.optString("implId", "").takeIf { it.isNotEmpty() }?.let { curImplId = it }
                                nextParams.optString("fromToken", "").takeIf { it.isNotEmpty() }?.let { curFromToken = it }
                            }
                            if (!pendingJournal.resolveForActiveRun(pendingAccount, "coin", sceneId, deliveryId)) {
                                logCoinFailure("任务[$title] 已复查但待核实记录无法解除，停止后续轮次")
                                break
                            }
                            Status.removeFlagToday(pendingKey)
                            if (readyAwardModel != null && coinAward.value) {
                                doAward(readyAwardModel)
                            }
                            logCoin("✅ 淘金币任务[$title] 服务端复查确认进度推进 ($nextTimes/${maxTimes ?: "?"})；$rewardTail")
                            onTaskProgressed?.invoke()
                            if (trippedDowngrade) {
                                logCoinWarn("🛑 检测到淘金币实际到账仅 +1 淘金币（疑似风控降权），已自动熔断暂停今日淘金币浏览与跳转任务以保护账号！")
                                break
                            }
                        }
                        CoinProgressReview.Result.UNCONFIRMED -> {
                            logCoinFailure("淘金币任务[$title] 结算请求成功，但服务端进度未确认；$rewardTail；停止后续轮次")
                            break
                        }
                    }
                } else if (isLimit) {
                    Status.setFlagToday(runKey)
                    Status.setFlagToday("coin::done::$id")
                    if (pendingJournal.resolveForActiveRun(pendingAccount, "coin", sceneId, deliveryId)) {
                        Status.removeFlagToday(pendingKey)
                    }
                    logCoin("🎯 任务[$title] 已达今日上限，按完成处理")
                    break
                } else if (isIdemp) {
                    logCoinFailure("任务[$title] 第${serverRound + 1}次遇幂等重复拦截(不可重复提交)，结束本项后续轮次")
                    break
                } else if (isRej) {
                    if (isExternalCallback) {
                        Status.setFlagToday("coin::ext_callback::$id")
                        if (pendingJournal.resolveForActiveRun(pendingAccount, "coin", sceneId, deliveryId)) {
                            Status.removeFlagToday(pendingKey)
                        }
                        logCoin("ℹ️ 淘金币外部跳转[$title] 需对方App端外回调（当前虚假跳转不切出），本次跳过")
                    } else if (settleSourceLimit && isJump) {
                        Status.setFlagToday("reject::$id")
                        Status.setFlagToday("coin::reject::$id")
                        if (pendingJournal.resolveForActiveRun(pendingAccount, "coin", sceneId, deliveryId)) {
                            Status.removeFlagToday(pendingKey)
                        }
                        logCoin("ℹ️ 淘金币跳转任务[$title] 服务端来源限制，今日跳过")
                    } else {
                        Status.setFlagToday("reject::$id")
                        Status.setFlagToday("coin::reject::$id")
                        failures.record()
                        // 铁律 2：单任务被拒只记入该任务的当日黑名单，绝不动全局 asac。
                        // 仅当多个不同任务连续报凭据级错误时，AsacManager 内部才会判定 asac 真失效。
                        val asacReset = AsacManager.reportCredentialFailure(
                            ApplicationHook.appContext, "coin::$id", "$title ($ecMsg)"
                        )
                        if (asacReset) {
                            logCoinWarn("任务[$title] 来源被拒，且多个任务均报凭据失效，已重置 asac 等待重新捕获")
                        } else {
                            logCoinWarn("任务[$title] 来源被拒(已记入今日黑名单)，今日跳过")
                        }
                    }
                    break
                } else {
                    if (ecMsg.isBlank() && RequestManager.wasLastRequestUnsentNetworkError()) {
                        if (pendingJournal.resolveForActiveRun(pendingAccount, "coin", sceneId, deliveryId)) {
                            Status.removeFlagToday(pendingKey)
                        }
                        logCoinFailure("任务[$title] 结算请求因网络不可用(${RequestManager.lastResponseRetCode()})未发出")
                    } else {
                        logCoinFailure("任务[$title] 结算未确认: $ecMsg")
                    }
                    break
                }

                // B4: 平滑随机轮间延时
                if (r + 1 < runs) {
                    TaskDelays.waitBetween(
                        category = false,
                        minimumMs = if (isCloudsail) 15_000L else if (isJump) 8_000L else 10_000L
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logCoinError("任务[$title] 执行异常: ${e.message}")
                break
            }
        }
        if (!ranAnyRound && !Status.hasFlagToday("coin::reject::$id")) {
            logCoin("ℹ️ 淘金币任务[$title] 今日已执行完对应轮次，跳过重复提交")
        }
    }

    /**
     * 检查并领取淘金币"今日累计奖励" (30、50、100 淘金币档位奖励)
     * 分别在完成 5、10、20 个任务时解锁，支持传入已拉取的 modelList 避免多余请求
     */
    private suspend fun checkAndClaimBonus(preloadedModel: List<JSONObject>? = null) {
        if (!coinBonus.value && !coinAward.value) return
        try {
            var model = preloadedModel
            if (model == null) {
                val reqTown = JSONObject().apply {
                    put("sceneId", "2141")
                    put("from", "tmnc")
                    put("bizCode", "taoCoin")
                    put("subBizCode", "town")
                    put("extendParams", "{}")
                    val asac = latestAsac
                    if (asac.isNotEmpty()) put("asac", asac)
                }
                val resp = RequestManager.requestString("mtop.coingame.town.task2", reqTown.toString(), version = "1.0", needEcode = true)
                val task2RetCode = RequestManager.lastResponseRetCode()
                val data = try { JSONObject(resp).optJSONObject("data") } catch (_: Throwable) { null }
                model = modelList(data)
                logCoin("累计奖励复查 task2 响应状态：${CoinResponseDiagnostics.describe(resp, model.size, task2RetCode)}")
                logCoin("累计奖励复查：task2 解析到 ${model.size} 项")

                if (model.isEmpty() && !RequestManager.isCircuitOpen()) {
                    val reqFallback = JSONObject().apply {
                        put("sceneId", "2141")
                        put("from", "page")
                        val asac = latestAsac
                        if (asac.isNotEmpty()) put("asac", asac)
                    }
                    val respFb = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", reqFallback.toString(), version = "1.0", needEcode = true)
                    val fbRetCode = RequestManager.lastResponseRetCode()
                    val dataFb = try { JSONObject(respFb).optJSONObject("data") } catch (_: Throwable) { null }
                    model = modelList(dataFb)
                    logCoin("累计奖励复查备用查询响应状态：${CoinResponseDiagnostics.describe(respFb, model.size, fbRetCode)}")
                    logCoin("累计奖励复查：备用查询解析到 ${model.size} 项")
                }
            }

            val matchedCount = model.count { t ->
                t.optJSONArray("subList") != null &&
                    (t.optString("id", "") == "89233" || t.optString("assetsMode", "") == "LINKED")
            }
            CoinBonusDiagnostics.failureMessage(model.size, matchedCount)?.let {
                logCoinFailure(it)
                return
            }

            var foundLinked = false
            var allTiersAlreadyDone = true
            for (t in model) {
                val id = t.optString("id", "")
                val assetsMode = t.optString("assetsMode", "")
                val subList = t.optJSONArray("subList")
                if (subList == null || (id != "89233" && assetsMode != "LINKED")) continue
                foundLinked = true

                logCoin("📋 检查淘金币今日累计奖励 (发现 ${subList.length()} 档奖励)...")

                for (j in 0 until subList.length()) {
                    val sub = subList.optJSONObject(j) ?: continue
                    val tp = sub.optJSONObject("taskParams")
                    if (tp == null) {
                        allTiersAlreadyDone = false
                        logCoinFailure("累计奖励第 ${j + 1} 档缺少 taskParams，无法判断或领取")
                        continue
                    }
                    val awardIdx = tp.optString("awardIndex", "${j + 1}")
                    val bDid = tp.optString("deliveryId", id.ifEmpty { "89233" })
                    val bkey = "coin::bonus::$bDid::$awardIdx"

                    val rewards = sub.optJSONArray("rewards")
                    val rResult = rewards?.optJSONObject(0)?.optJSONObject("result")
                    val coinAmount = rResult?.optString("displayFinalCount", "")
                        ?.ifEmpty { rResult.optString("finalCount", "") }
                        ?.ifEmpty { rResult.optString("displayMaxCount", "") }
                        ?.ifEmpty { rResult.optString("baseCount", "") }
                        ?.ifEmpty { rResult.optString("amount", "") }
                        ?: ""
                    val configuredReward = if (coinAmount.isNotEmpty()) "$coinAmount 淘金币" else "奖励"
                    val claimedLine = CoinLogFormatting.formatBonusClaimedLine(awardIdx, coinAmount)
                    val threshold = sub.optInt("awardThreshold", 0)

                    // 1. 判断真实领取状态 (注意: assets.extra.completeDesc="已领取" 是静态文案模板，不可作为状态依据！)
                    val status = sub.optString("status", "")
                    val isComplete = sub.optBoolean("complete", false) || sub.optString("complete") == "true"
                    val rewardsArr = sub.optJSONArray("rewards")
                    val rewardObj = rewardsArr?.optJSONObject(0)
                    val rewardErrorCode = rewardObj?.optString("errorCode", "") ?: ""
                    val isSent = rewardErrorCode == "SENT" || rewardObj?.optBoolean("win", false) == true

                    // 真正已领取的条件：状态为已发放/已领取，或奖励为SENT，或今日已领标记
                    val isAlreadyClaimed = status == "AWARDED" || status == "RECEIVED" || status == "FINISHED" || isSent

                    if (isAlreadyClaimed) {
                        Status.setFlagToday(bkey)
                        logCoin(claimedLine)
                        continue
                    }

                    // 历史日标记也用于自动发放和当日拒领，只用于防重，不能证明已入账。
                    when (Status.readFlagToday(bkey)) {
                        true -> {
                            logCoin(claimedLine)
                            continue
                        }
                        null -> {
                            allTiersAlreadyDone = false
                            logCoinFailure("累计奖励第 $awardIdx 档：无法读取该账号的今日处理记录，未发送领奖请求")
                            continue
                        }
                        false -> Unit
                    }

                    // 2. 按服务端完成记录及状态判断；按钮文案是静态模板，不代表已解锁。
                    val progStatus = sub.optJSONObject("progress")?.optString("status", "") ?: ""
                    val completedCount = sub.optJSONArray("proceeds")?.length() ?: 0
                    val canClaim = CoinBonusEligibility.canClaim(status, progStatus, isComplete, completedCount, threshold)

                    if (!canClaim) {
                        allTiersAlreadyDone = false
                        logCoin("⏳ 今日累计奖励第 $awardIdx 档 ($configuredReward): 未确认可领取 (门槛 $threshold，完成记录 $completedCount)")
                        continue
                    }

                    // 3. 执行领取 mtop.taobao.pentaprism.scene.award
                    val awardReq = JSONObject().apply {
                        put("activityId", tp.optString("activityId", "100089"))
                        put("awardIndex", awardIdx)
                        put("deliveryId", bDid)
                        put("from", tp.optString("from", "tmnc"))
                        put("fromToken", tp.optString("fromToken", ""))
                        put("implId", tp.optString("implId", ""))
                        put("samplingRate", "0")
                        put("sceneId", tp.optString("sceneId", "5365"))
                        put("bizCode", tp.optString("bizCode", "taoCoin"))
                        put("subBizCode", tp.optString("subBizCode", "town"))
                        val asac = latestAsac
                        if (asac.isNotEmpty()) put("asac", asac)
                    }
                    if (RequestManager.isCircuitOpen()) { allTiersAlreadyDone = false; break }
                    val account = UserMap.currentUid.orEmpty()
                    val journal = ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
                    if (account.isBlank() || journal == null) {
                        allTiersAlreadyDone = false
                        logCoinFailure("累计奖励第 $awardIdx 档无法创建待核实记录，未发送请求")
                        continue
                    }
                    val awardScene = awardReq.optString("sceneId")
                    val awardKey = "$bDid:$awardIdx"
                    val ares = journal.submitOnce(account, "coin-award", awardScene, awardKey) {
                        RequestManager.requestString("mtop.taobao.pentaprism.scene.award", awardReq.toString(), version = "1.0", needEcode = true)
                    }
                    if (ares == null) {
                        allTiersAlreadyDone = false
                        logCoinFailure("累计奖励第 $awardIdx 档存在待核实记录或存储不可用，未重复发送")
                        continue
                    }
                    if (ares.isBlank() && RequestManager.wasLastRequestUnsentNetworkError()) {
                        allTiersAlreadyDone = false
                        journal.resolveForActiveRun(account, "coin-award", awardScene, awardKey)
                        logCoinFailure("累计奖励第 $awardIdx 档网络不可用(${RequestManager.lastResponseRetCode()})，请求未发出")
                        continue
                    }
                    val aData = try { JSONObject(ares).optJSONObject("data") } catch (_: Throwable) { null }
                    val aEc = aData?.optString("errorCode", "") ?: ""
                    val aRepeat = aEc.contains("repeat") || ares.contains("AWARD_REPEAT") || ares.contains("all awards have been sent")
                    val isRealSuccess = aEc.equals("success", ignoreCase = true) && !aRepeat

                    when {
                        aRepeat -> {
                            Status.setFlagToday(bkey)
                            journal.resolveForActiveRun(account, "coin-award", awardScene, awardKey)
                            logCoin(claimedLine)
                        }
                        isRealSuccess -> {
                            Status.setFlagToday(bkey)
                            journal.resolveForActiveRun(account, "coin-award", awardScene, awardKey)
                            val expectedBonus = RewardReceiptExtractor.extractConfiguredFromTaskJson(sub.toString(), "淘金币")
                            val settledBonus = RewardReceiptExtractor.extractSettledFromResponse(ares, bDid, "淘金币")
                            settledBonus?.numericAmount?.let { sessionConfirmedCoins += it }
                            logCoin("✅ 淘金币今日累计奖励第 $awardIdx 档领取成功，${RewardReceiptExtractor.formatSettlementTail(settledBonus, expectedBonus)}")
                        }
                        ares.contains("only_auto_award_allowed") -> {
                            Status.setFlagToday(bkey)
                            logCoin("ℹ️ 今日累计奖励第 $awardIdx 档 为自动发放类，跳过手动领取")
                        }
                        ares.contains("task_not_complete") -> {
                            allTiersAlreadyDone = false
                            Status.setFlagToday(bkey)
                            logCoinFailure("⚠️ 今日累计奖励第 $awardIdx 档 领取被拒：尚未达标，今日暂不重试")
                        }
                        ares.contains("param_invalid") -> {
                            allTiersAlreadyDone = false
                            logCoinError("❌ 今日累计奖励第 $awardIdx 档 领奖参数错误(awardIndex=$awardIdx): ${ares.take(120)}")
                        }
                        else -> {
                            allTiersAlreadyDone = false
                            logCoinFailure("今日累计奖励第 $awardIdx 档 领取反馈: $aEc (${aData?.optString("errorMsg", "")})")
                        }
                    }
                    delay(500L)
                }
            }
            if (foundLinked && allTiersAlreadyDone) {
                allBonusTiersHandledThisRound = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logCoinError("今日累计奖励检查异常: ${e.message}")
        }
    }

    private data class CoinTriggerResult(
        val isSucc: Boolean,
        val isIdemp: Boolean,
        val isRej: Boolean,
        val isLimit: Boolean,
        val ecMsg: String
    )
}
