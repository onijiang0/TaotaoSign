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
import com.mangi.taotaosign.util.JumpExecutionMode
import com.mangi.taotaosign.util.JumpProtocol
import com.mangi.taotaosign.util.JumpTaskPolicy
import com.mangi.taotaosign.util.Log

import com.mangi.taotaosign.util.InteractiveTaskFilter
import com.mangi.taotaosign.util.Notify
import com.mangi.taotaosign.util.RandomUtil
import com.mangi.taotaosign.util.TradeTaskFilter
import com.mangi.taotaosign.util.maps.UserMap
import java.io.File

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.json.JSONObject



/**

 * 芭芭农场任务模块 (ModelTask)

 * 完整对齐芭芭农场核心场景 (5387 集肥料核心面板 + 8773 签到辅助场景)

 * 涵盖：限时挑战连续签到 + 家庭亲密度 + 集肥料自动做任务(精选好物/心仪宝贝多轮循环/跳转模拟点击/礼包领取) + 自动浇水

 */

class FarmTask : ModelTask() {

    internal enum class WateringReceipt { CONFIRMED, READY_TO_HARVEST, LIMIT_OR_EMPTY, UNCONFIRMED }



    companion object {

        private const val TAG = "FarmTask"
        private const val ACTUAL_CREDIT_NOTICE = "实际入账请以淘宝活动明细为准"



        val farmChallenge = BooleanModelField("farm_challenge", "限时挑战·连续签到", true)

        val farmWidget = BooleanModelField("farm_widget", "桌面小组件·明日7点领肥料", true)

        val farmRabbit = BooleanModelField("farm_rabbit", "兔子挖肥料(只读检测满50自动领)", true)

        val farmNovel = BooleanModelField("farm_novel", "看小说·阅读领肥料(真实3档渐进)", true)

        val farmTeam = BooleanModelField("farm_team", "家庭亲密度领肥料", true)

        val farmTaskDo = BooleanModelField("farm_task_do", "集肥料·自动做任务总开关", true)

        val farmTaskBrowse = BooleanModelField("farm_task_browse", "精选好物与商品搜索(含多轮循环)", true)

        val farmTaskJump = BooleanModelField("farm_task_jump", "端内跳转模拟类(特价版/闲鱼/拍照等)", true)

        val farmTaskExternal = BooleanModelField("farm_task_external", "外部App跳转类(防风控默认关)", false, "默认关闭并跳过强回调外部App，消除 REQUEST_SOURCE_REJECT 拒收风险；可在调度策略中切换。")

        val farmTaskShare = BooleanModelField("farm_task_share", "分享助力类(做不了默认关)", false)

        val farmTaskGame = BooleanModelField("farm_task_game", "游戏互动类(做不了默认关)", false)

        val farmTaskAward = BooleanModelField("farm_task_award", "自动领肥料礼包与奖励", true)

        val farmWater = BooleanModelField("farm_water", "自动浇水", true)

        val farmDouble = BooleanModelField("farm_double", "双倍卡领取", true)

        val farmQuery = BooleanModelField("farm_query", "农场状态查询与盘点", true)



        private fun logFarm(msg: String) = Log.farm(TAG, msg)

        private fun logFarmWarn(msg: String) = Log.farm(TAG, "⚠️ $msg")

        internal fun classifyWateringResponse(resp: String): WateringReceipt {
            if (resp.isBlank()) return WateringReceipt.UNCONFIRMED
            val lower = resp.lowercase(java.util.Locale.ROOT)
            if (lower.contains("fertilizer_not_enough") ||
                lower.contains("not_enough") ||
                lower.contains("reach_limit") ||
                lower.contains("reach_upper_limit") ||
                resp.contains("肥料不足") ||
                resp.contains("已成熟")
            ) {
                return WateringReceipt.LIMIT_OR_EMPTY
            }
            val root = try {
                Json.parseToJsonElement(resp) as? JsonObject
            } catch (_: Throwable) {
                null
            } ?: return WateringReceipt.UNCONFIRMED
            val ret = root["ret"] as? JsonArray
            val retSuccess = ret != null && ret.isNotEmpty() && ret.all { elem ->
                val code = (elem as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                code != null && (code.equals("SUCCESS", true) || code.startsWith("SUCCESS::", true))
            }
            if (!retSuccess) return WateringReceipt.UNCONFIRMED
            val data = root["data"] as? JsonObject
            if (data == null || data.isEmpty()) return WateringReceipt.UNCONFIRMED
            val errorCode = (data["errorCode"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val isSuccess = (data["isSuccess"] as? JsonPrimitive)?.booleanOrNull
            if (errorCode.isNotEmpty() && !errorCode.equals("success", true)) return WateringReceipt.UNCONFIRMED
            if (isSuccess == false) return WateringReceipt.UNCONFIRMED
            val canExchange = (data["canExchange"] as? JsonPrimitive)?.contentOrNull
            if (canExchange.equals("true", true)) return WateringReceipt.READY_TO_HARVEST
            if (BusinessReceipt.isConfirmed(resp)) return WateringReceipt.CONFIRMED
            val hasWateringPayload = listOf("canExchange", "plantInfo", "fertilizer", "currentProgress", "waterCount", "seedInfo")
                .any { key -> data.containsKey(key) }
            return if (hasWateringPayload) WateringReceipt.CONFIRMED else WateringReceipt.UNCONFIRMED
        }

    }

    private var failures = TaskFailureSummary()
    private fun isMissActionError(response: JSONObject?): Boolean {
        val ret = response?.optJSONArray("ret") ?: return false
        return (0 until ret.length()).any { ret.optString(it).substringBefore("::") == "MISS_ACTION_ERROR" }
    }

    private fun claimFailureReason(response: JSONObject?): String {
        if (isMissActionError(response)) {
            return "服务端未匹配该操作（MISS_ACTION_ERROR）"
        }
        return "领取响应未确认，未标记完成"
    }

    @Volatile
    private var sessionConfirmedFertilizer: Long = 0L

    private fun logFarmFailure(msg: String) {
        failures.record()
        logFarmWarn(msg)
    }
    private fun logFarmError(msg: String) {
        failures.record()
        Log.farm(TAG, "❌ $msg")
        Log.error(TAG, msg)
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

    private fun queryItemModel(data: JSONObject?, deliveryId: String): JSONObject? {
        if (data == null) return null
        val models = mutableListOf<JSONObject>()
        data.optJSONObject("model")?.let(models::add)
        data.optJSONArray("model")?.let { array ->
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.let(models::add)
            }
        }
        return models.firstOrNull { item ->
            val params = item.optJSONObject("taskParams")
            params?.optString("deliveryId", item.optString("id", "")) == deliveryId ||
                    item.optString("id", "") == deliveryId
        } ?: models.firstOrNull()
    }



    override fun getName(): String = "芭芭农场"

    override fun getGroup(): ModelGroup = ModelGroup.FARM

    override fun getIcon(): String = "svg/group/farm.svg"



    override fun getFields(): ModelFields {

        val f = ModelFields()

        f.addField(farmChallenge)

        f.addField(farmWidget)

        f.addField(farmRabbit)

        f.addField(farmNovel)

        f.addField(farmTeam)

        f.addField(farmTaskDo)

        f.addField(farmTaskBrowse)

        f.addField(farmTaskJump)

        f.addField(farmTaskExternal)

        f.addField(farmTaskShare)

        f.addField(farmTaskGame)

        f.addField(farmTaskAward)

        f.addField(farmWater)

        f.addField(farmDouble)

        f.addField(farmQuery)

        return f

    }



    override suspend fun runSuspend() {

        failures = TaskFailureSummary()
        sessionConfirmedFertilizer = 0L

        logFarm("🌱 芭芭农场任务流程启动")



        // 1. 限时挑战·连续签到 (5天挑战领80000肥料)
        if (!RequestManager.isCircuitOpen() && farmChallenge.value) {
            TaskTurnGate.withTurn("farm") {
                Notify.updateTaskProgress("芭芭农场", "限时挑战·连续签到")
                execMultiDayChallenge()
            }
        }

        // 2. 桌面小组件·明日7点领肥料 (11000 肥料)
        if (!RequestManager.isCircuitOpen() && farmWidget.value) {
            TaskTurnGate.withTurn("farm") {
                Notify.updateTaskProgress("芭芭农场", "桌面小组件·领肥料")
                execWidgetReward()
            }
        }

        // 3. 兔子挖肥料 (地洞小兔 50 肥料)
        if (!RequestManager.isCircuitOpen() && farmRabbit.value) {
            TaskTurnGate.withTurn("farm") {
                Notify.updateTaskProgress("芭芭农场", "兔子挖肥料")
                execRabbitReward()
            }
        }

        // 4. 看小说领肥料 (2400 肥料)
        if (!RequestManager.isCircuitOpen() && farmNovel.value) {
            TaskTurnGate.withTurn("farm") {
                Notify.updateTaskProgress("芭芭农场", "看小说领肥料")
                execNovelTask()
            }
        }

        // 5. 家庭亲密度领肥料 (对齐原版 execFarmTeam)
        if (!RequestManager.isCircuitOpen() && farmTeam.value) {
            TaskTurnGate.withTurn("farm") {
                Notify.updateTaskProgress("芭芭农场", "家庭亲密度领肥料")
                execTeamIntimacy()
            }
        }

        // 6. 集肥料·自动做任务 (场景 5387 核心任务面板 + 8773 签到)
        if (!RequestManager.isCircuitOpen() && farmTaskDo.value) {
            Notify.updateTaskProgress("芭芭农场", "集肥料做任务")
            execFarmTasks()
        }

        // 4. 农场状态查询与自动浇水 (严格尊重开关)
        if (!RequestManager.isCircuitOpen() && (farmQuery.value || farmWater.value)) {
            TaskTurnGate.withTurn("farm") {
                Notify.updateTaskProgress("芭芭农场", "农场状态盘点")
                val waterLeft = queryOrchardWaterLeft()
                if (farmWater.value && waterLeft > 0) {
                    Notify.updateTaskProgress("芭芭农场", "自动浇水 (可浇 $waterLeft 次)")
                    execWatering(waterLeft)
                } else if (!farmWater.value) {
                    logFarm("💧 自动浇水已由设置关闭 (跳过)")
                }
            }
        }



        if (RequestManager.isNetworkPaused()) {
            logFarm("⏸️ 检测到断网暂停信号，提前结束本轮芭芭农场任务")
        }
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        failures.throwIfFailed()
        logFarm(
            if (sessionConfirmedFertilizer > 0L) "🌱 芭芭农场任务流程结束（本轮服务端确认入账 +$sessionConfirmedFertilizer 肥料）"
            else "🌱 芭芭农场任务流程结束"
        )

    }



    /**

     * 芭芭农场限时挑战·连续签到 (5天内完成5天挑战得80000肥料)

     */

    private suspend fun execMultiDayChallenge() {

        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date())

        val key = "farm::challenge::$today"

        if (Status.hasFlagToday(key)) {

            logFarm("🌱 农场限时挑战今日已达成 (跳过)")

            return

        }



        logFarm("🌱 农场——限时挑战·连续签到——")

        try {

            val asac = AsacManager.latestAsac

            val initParams = "{\"action\":\"initGame\",\"hdFrom\":\"tmall_farm_shouye\",\"supportWidgetTask\":true,\"hasInstalledWidget\":false,\"isIconSupport\":true,\"isIconAddButtonShowing\":false}"

            val initData = JSONObject().apply {

                put("sceneCode", "FUGUO")

                put("bizCode", "multiDayCumulativeTask")

                put("asac", asac)

                put("params", initParams)

            }

            val initResp = RequestManager.requestString("mtop.tmall.farm.gaia.base.new.extra.set.security", initData.toString(), version = "1.0")



            val boardParams = "{\"action\":\"showTaskBoard\",\"hdFrom\":\"tmall_farm_shouye\",\"supportWidgetTask\":true,\"hasInstalledWidget\":true,\"isIconSupport\":true,\"isIconAddButtonShowing\":false}"

            val boardData = JSONObject().apply {

                put("sceneCode", "FUGUO")

                put("bizCode", "multiDayCumulativeTask")

                put("from", "FUGUO")

                put("params", boardParams)

            }

            val boardResp = RequestManager.requestString("mtop.tmall.farm.gaia.base.new.extra.set", boardData.toString(), version = "1.0")



            if (boardResp.contains("今日挑战已完成") || initResp.contains("今日挑战已完成")) {
                Status.setFlagToday(key)
                logFarm("🌱 农场限时挑战: 今日挑战已完成 ✅")
            } else {
                val signParams = "{\"action\":\"signIn\",\"hdFrom\":\"tmall_farm_shouye\"}"
                val signData = JSONObject().apply {
                    put("sceneCode", "FUGUO")
                    put("bizCode", "multiDayCumulativeTask")
                    put("asac", asac)
                    put("params", signParams)
                }
                if (RequestManager.isCircuitOpen()) return
                val account = UserMap.currentUid.orEmpty()
                val journal = ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
                if (account.isBlank() || journal == null) {
                    logFarmFailure("农场限时签到无法创建待核实记录，未发送请求")
                    return
                }
                val signResp = journal.submitOnce(account, "farm-sign", "challenge", "sign") {
                    RequestManager.requestString("mtop.tmall.farm.gaia.base.new.extra.set.security", signData.toString(), version = "1.0")
                } ?: run {
                    logFarmFailure("农场限时签到存在待核实记录或存储不可用，未重复发送")
                    return
                }
                if (signResp.isBlank() && RequestManager.wasLastRequestUnsentNetworkError()) {
                    journal.resolveForActiveRun(account, "farm-sign", "challenge", "sign")
                    logFarmFailure("农场限时挑战签到：网络不可用(${RequestManager.lastResponseRetCode()})，请求未发出")
                    return
                }
                val sJson = try { JSONObject(signResp) } catch (_: Throwable) { null }
                val sData = sJson?.optJSONObject("data")
                val isSignSuccess = sData?.optString("isSuccess", "") == "true" || sData?.optBoolean("isSuccess", false) == true
                val isSignRepeat = signResp.contains("今日挑战已完成") || signResp.contains("已签到") || signResp.contains("repeat") || signResp.contains("REPEAT")

                if (isSignSuccess) {
                    Status.setFlagToday(key)
                    journal.resolveForActiveRun(account, "farm-sign", "challenge", "sign")
                    logFarm("🎉 芭芭农场限时挑战: 签到成功！")
                } else if (isSignRepeat) {
                    Status.setFlagToday(key)
                    journal.resolveForActiveRun(account, "farm-sign", "challenge", "sign")
                    logFarm("ℹ️ 芭芭农场限时挑战: 今日挑战已完成 ✅")
                } else if (isMissActionError(sJson)) {
                    Status.setFlagToday(key)
                    journal.resolveForActiveRun(account, "farm-sign", "challenge", "sign")
                    logFarm("ℹ️ 农场限时挑战签到：服务端未开放该操作（MISS_ACTION_ERROR），今日跳过")
                } else {
                    logFarmFailure("农场限时挑战签到：${claimFailureReason(sJson)}")
                }
            }

        } catch (e: Throwable) {

            if (e is kotlinx.coroutines.CancellationException) throw e
            logFarmError("农场限时挑战执行异常: ${e.message}")

        }

    }



    /**

     * 芭芭农场桌面小组件·明日7点领肥料

     */

    private suspend fun execWidgetReward() {

        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date())

        val key = "farm::widget::$today"

        if (Status.hasFlagToday(key)) {

            logFarm("⏰ 农场桌面小组件: 今日已核销 (跳过)")

            return

        }



        logFarm("⏰ 芭芭农场——桌面小组件·明日7点领肥料——")

        try {

            val asac = AsacManager.latestAsac

            val cal = java.util.Calendar.getInstance()

            val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)



            // 1. 模拟已安装桌面小组件同步状态

            val boardParams = "{\"action\":\"showTaskBoard\",\"hdFrom\":\"tmall_farm_shouye\",\"supportWidgetTask\":true,\"hasInstalledWidget\":true,\"isIconSupport\":true,\"isIconAddButtonShowing\":false}"

            val boardData = JSONObject().apply {

                put("sceneCode", "FUGUO")

                put("bizCode", "multiDayCumulativeTask")

                put("from", "FUGUO")

                put("params", boardParams)

            }

            RequestManager.requestString("mtop.tmall.farm.gaia.base.new.extra.set", boardData.toString(), version = "1.0")



            delay(1000L)



            // 2. 7点及之后开放领取 11000 肥料礼包

            if (hour >= 7) {

                val claimParams = "{\"action\":\"claimWidgetReward\",\"hdFrom\":\"tmall_farm_shouye\",\"supportWidgetTask\":true,\"hasInstalledWidget\":true}"

                val claimData = JSONObject().apply {

                    put("sceneCode", "FUGUO")

                    put("bizCode", "multiDayCumulativeTask")

                    put("asac", asac)

                    put("params", claimParams)

                }

                val claimResp = RequestManager.requestString("mtop.tmall.farm.gaia.base.new.extra.set.security", claimData.toString(), version = "1.0")
                val cJson = try { JSONObject(claimResp) } catch (_: Throwable) { null }
                val cData = cJson?.optJSONObject("data")
                val isClaimSuccess = cData?.optString("isSuccess", "") == "true" || cData?.optBoolean("isSuccess", false) == true

                if (isClaimSuccess) {
                    Status.setFlagToday(key)
                    logFarm("🎉 农场桌面小组件: 7点肥料奖励领取成功！")
                } else if (isMissActionError(cJson)) {
                    Status.setFlagToday(key)
                    logFarm("ℹ️ 农场桌面小组件：服务端未开放该操作（MISS_ACTION_ERROR），今日跳过")
                } else {
                    logFarmFailure("农场桌面小组件：${claimFailureReason(cJson)}")
                }

            } else {

                logFarm("⏰ 农场桌面小组件: 当前未满7点 (将在07:00后开放领取，已激活小组件凭据)")

            }

        } catch (e: Throwable) {

            if (e is kotlinx.coroutines.CancellationException) throw e
            logFarmFailure("桌面小组件领肥料执行异常: ${e.message}")

        }

    }



        /**

     * 芭芭农场兔子挖肥料 (只读检测，达到 50 肥料或封顶时自动领取)

     */

    suspend fun execRabbitReward() {

        logFarm("🐰 芭芭农场——兔子挖肥料(只读检测)——")

        try {

            // 1. 只读查询当前累积肥料与速度

            val queryReq = JSONObject().apply {

                put("sceneCode", "FUGUO")

                put("from", "selfProduct")

                put("hdFrom", "")

            }

            val queryResp = RequestManager.requestString("mtop.tmall.farm.orchard.extra.get", queryReq.toString(), version = "1.0")

            val queryJson = try { JSONObject(queryResp) } catch (_: Throwable) { null }

            val selfProduct = queryJson?.optJSONObject("data")?.optJSONObject("selfProduct")



            if (selfProduct == null) {

                logFarmFailure("🐰 兔子挖肥料: 未获取到 selfProduct 状态数据 (跳过)")

                return

            }



            val amountStr = selfProduct.optString("amount", "0")

            val maxAmountStr = selfProduct.optString("maxAmount", "50")

            val speedStr = selfProduct.optString("speed", "0.2")

            val rabbitType = selfProduct.optString("rabbitType", "")



            val curAmount = amountStr.toDoubleOrNull() ?: 0.0

            val maxAmount = maxAmountStr.toDoubleOrNull() ?: 50.0



            logFarm("🐰 兔子挖肥料: 当前累积 ${String.format(java.util.Locale.CHINA, "%.1f", curAmount)}/$maxAmount 肥料 (挖肥速度: ${speedStr}/s, 等级: $rabbitType)")



            // 2. 严格按要求只读判断：未达到 50 且未达到上限则不领取

            if (curAmount < 50.0 && curAmount < maxAmount) {

                logFarm("🐰 兔子挖肥料: 肥料未满 50 (当前 ${String.format(java.util.Locale.CHINA, "%.1f", curAmount)}/$maxAmount)，保持只读，暂不领取")

                return

            }



            // 3. 达到 50 肥料或已满上限，执行真实领取

            logFarm("🐰 兔子挖肥料: 已累积满 50 肥料 (${curAmount}/$maxAmount)，开始领取...")

            val asac = AsacManager.latestAsac
            if (asac.isBlank()) {
                logFarmFailure("🐰 兔子挖肥料: 当前无可用 asac 凭据 (尚未从宿主真实流量捕获)，本次领取跳过以免触发风控")
                return
            }

            val collectReq = JSONObject().apply {

                put("sceneCode", "FUGUO")

                put("bizCode", "selfProduct")

                put("bizParam", "{\"action\":\"collect\"}")

                put("asac", asac)

            }

            val collectResp = RequestManager.requestString("mtop.tmall.farm.orchard.extra.set.security", collectReq.toString(), version = "1.0")
            val cJson = try { JSONObject(collectResp) } catch (_: Throwable) { null }
            val cData = cJson?.optJSONObject("data")
            val ret = cJson?.optJSONArray("ret")
            val gatewayOk = ret != null && ret.length() > 0 && (0 until ret.length()).all {
                ret.optString(it).substringBefore("::").equals("SUCCESS", true)
            }
            val collected = cData?.optDouble("colletedAmount", Double.NaN) ?: Double.NaN
            val isSuccess = gatewayOk && cData != null &&
                cData.optString("errorCode", "").lowercase() in setOf("", "success", "0") &&
                if (cData.has("isSuccess")) cData.optBoolean("isSuccess", false)
                else collected.isFinite() && collected > 0 && cData.optDouble("amount", Double.NaN) == 0.0

            if (isSuccess) {
                val accReq = JSONObject().apply { put("sceneCode", "FUGUO") }
                RequestManager.requestString("mtop.tmall.farm.orchard.main.account", accReq.toString(), version = "1.0")
                logFarm("兔子挖肥料: 领取响应成功，实际到账以淘宝明细为准")
            } else {
                logFarmFailure("🐰 兔子挖肥料: 领取未确认")
            }

        } catch (e: Throwable) {

            if (e is kotlinx.coroutines.CancellationException) throw e
            logFarmFailure("兔子挖肥料执行异常: ${e.message}")

        }

    }



    /**

     * 芭芭农场看小说领肥料 (对齐真实 contentHub / farm_hub 任务体系)

     */

    suspend fun execNovelTask() {

        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date())

        val key = "farm::novel::$today"

        if (Status.hasFlagToday(key)) {

            logFarm("📖 芭芭农场看小说领肥料: 今日所有阅读奖励已领完 (跳过)")

            return

        }



        logFarm("📖 芭芭农场——看小说领肥料——")

        try {

            val asac = AsacManager.latestAsac
            if (asac.isBlank()) {
                logFarmFailure("📖 看小说领肥料: 当前无可用 asac 凭据，本次跳过 (等待宿主真实流量重新捕获)")
                return
            }



            // 1. 查询当前小说任务状态与各档位

            val renderReq = JSONObject().apply {

                put("command", "ecology.channel.landing.task.render")

                put("extParams", "{\"channel\":\"farm_hub\"}")

                put("asac", asac)

            }

            val renderResp = RequestManager.requestString("mtop.taobao.novel.securitySet", renderReq.toString(), version = "1.0")

            val renderJson = try { JSONObject(renderResp) } catch (_: Throwable) { null }

            val taskInfoVO = renderJson?.optJSONObject("data")?.optJSONObject("data")?.optJSONObject("taskInfoVO")



            if (taskInfoVO == null) {

                logFarmFailure("📖 看小说领肥料: 未获取到任务配置，状态未确认")

                return

            }



            val isAllComplete = taskInfoVO.optBoolean("complete", false)
            if (isAllComplete) {
                Status.setFlagToday(key)
                logFarm("📖 看小说领肥料: 今日所有阶段均已领取完毕 (跳过)")
                return
            }

            val totalProcess = taskInfoVO.optInt("totalProcessNum", 0)

            val subList = taskInfoVO.optJSONArray("subList") ?: org.json.JSONArray()
            if (subList.length() == 0) {
                logFarm("📖 看小说领肥料: 未发现有效领奖阶段 (跳过)")
                return
            }

            logFarm("📖 看小说领肥料: 当前累计阅读时长 ${totalProcess}秒，共有 ${subList.length()} 个领奖阶段")



            var hasUnfinished = false

            for (i in 0 until subList.length()) {

                val sub = subList.getJSONObject(i)

                val threshold = sub.optInt("awardThreshold", 0)

                val status = sub.optString("status", "")

                val isComplete = sub.optBoolean("complete", false)



                var rewardAmount = 0

                val rewards = sub.optJSONArray("rewards")

                if (rewards != null && rewards.length() > 0) {

                    rewardAmount = rewards.getJSONObject(0).optJSONObject("result")?.optInt("maxCount", 0) ?: 0

                }



                if (isComplete || status == "CURRENT_COMPLETE") {

                    logFarm("📖 看小说领肥料: 第${i + 1}档 (${threshold}秒, +${rewardAmount}肥料) [已领取]")

                    continue

                }



                hasUnfinished = true

                logFarm("📖 看小说领肥料: 开始执行第${i + 1}档 (${threshold}秒, 奖励 +${rewardAmount}肥料)...")



                // 上报阅读时长增量

                val incSecond = (threshold - totalProcess).coerceAtLeast(35)

                val reportReq = JSONObject().apply {

                    put("command", "ecology.channel.report.user.book.record.command")

                    put("extParams", JSONObject().apply {

                        put("channel", "farm_hub")

                        put("bookId", "20240408100026970040009")

                        put("chapterId", "20240408120094359110115")

                        put("paragraphIndex", 10 + i * 5)

                        put("browseType", "READ")

                        put("readingIncrementSecond", incSecond)

                    }.toString())

                }

                val reportResp = RequestManager.requestString("mtop.taobao.novel.set", reportReq.toString(), version = "1.0")



                delay(3000L)



                // 再次查验是否发放成功
                val checkResp = RequestManager.requestString("mtop.taobao.novel.securitySet", renderReq.toString(), version = "1.0")
                val checkJson = try { JSONObject(checkResp) } catch (_: Throwable) { null }
                val checkTaskInfo = checkJson?.optJSONObject("data")?.optJSONObject("data")?.optJSONObject("taskInfoVO")
                val newTotalProcess = checkTaskInfo?.optInt("totalProcessNum", totalProcess) ?: totalProcess
                val checkSubList = checkTaskInfo?.optJSONArray("subList")
                val checkSub = if (checkSubList != null && i < checkSubList.length()) checkSubList.getJSONObject(i) else null
                val checkComplete = checkSub?.optBoolean("complete", false) ?: false
                val checkStatus = checkSub?.optString("status", "") ?: ""

                if (checkComplete || checkStatus == "CURRENT_COMPLETE") {
                    logFarm("看小说领肥料: 第${i + 1}档 (${threshold}秒) 服务端显示已完成，实际到账以淘宝明细为准")
                } else {
                    if (newTotalProcess <= totalProcess) {
                        Status.setFlagToday(key)
                        logFarmFailure("⚠️ 看小说领肥料: 第${i + 1}档上报后阅读时长未被计入 (仍为 ${newTotalProcess}秒，农场任务列表中未展示该任务，服务端未激活或未达标)，停止后续档位")
                        break
                    } else {
                        logFarm("📖 看小说领肥料: 第${i + 1}档已累计至 ${newTotalProcess}秒 (目标 ${threshold}秒, 状态: $checkStatus)")
                    }
                }

                delay(1500L)

            }



            if (!hasUnfinished) {

                Status.setFlagToday(key)

                logFarm("🎉 看小说领肥料: 今日所有档位均已全部领完！")

            }

        } catch (e: Throwable) {

            if (e is kotlinx.coroutines.CancellationException) throw e
            logFarmFailure("看小说领肥料执行异常: ${e.message}")

        }

    }



    /**

     * 家庭亲密度领取 (对齐原版 execFarmTeam)

     */

    private suspend fun execTeamIntimacy() {

        logFarm("🌱 农场——家庭亲密度领肥料——")

        val codes = ArrayList<String>()

        var intimacy = ""



        try {

            val req = "{\"sceneCode\":\"FUGUO\"}"

            val ti = RequestManager.requestString("mtop.tmall.farm.orchard.team.getTeamTaskInfo", req, version = "1.0")

            if (ti.isNotEmpty() && ti.contains("SUCCESS")) {

                val data = JSONObject(ti).optJSONObject("data") ?: run {
                    logFarmFailure("家庭亲密度查询响应缺少数据")
                    return
                }

                    intimacy = data.optString("intimacy", "")
                    val rl = data.optJSONArray("rewardList") ?: run {
                        logFarmFailure("家庭亲密度查询响应缺少奖励列表")
                        return
                    }
                        val totalTiers = rl.length()
                        var rewardedCount = 0
                        for (i in 0 until totalTiers) {
                            val rw = rl.optJSONObject(i) ?: continue
                            val rc = rw.optString("rewardCode", "")
                            if (rc.isEmpty()) continue
                            val can = rw.optBoolean("canReward", false)
                            val had = rw.optBoolean("hasRewarded", false)
                            if (had) {
                                rewardedCount++
                                continue
                            }
                            if (!can) continue
                            codes.add(rc)
                        }

                        if (codes.isEmpty()) {
                            if (totalTiers > 0 && rewardedCount >= totalTiers) {
                                logFarm("🌱 农场·家庭亲密度 (当前亲密度 $intimacy): 共 $totalTiers 个档位奖励已全部领取完毕")
                            } else {
                                logFarm("🌱 农场·家庭亲密度 (当前亲密度 $intimacy): 已领 $rewardedCount/$totalTiers 档，暂无新达标档位")
                            }
                            return
                        } else {
                            logFarm("🌱 农场·家庭亲密度当前亲密度 $intimacy, 已领 $rewardedCount/$totalTiers 档，正在领取 ${codes.size} 个新档位...")
                        }
            } else {
                logFarmFailure("⚠️ 芭芭农场家庭亲密度数据获取未成功: " + (if (ti.length > 80) ti.substring(0, 80) else ti))
                return
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            logFarmFailure("亲密度面板解析异常: ${t.message}")
            return
        }

        if (codes.isEmpty()) {
            logFarm("农场·家庭亲密度无待领档位 (当前亲密度 $intimacy)")
            return
        }

        val pendingVerifyCodes = ArrayList<String>()
        for (code in codes) {

            if (RequestManager.isCircuitOpen()) break
            val key = "farm::team::$code"

            if (Status.hasFlagToday(key)) continue



            try {

                val claimReq = "{\"sceneCode\":\"FUGUO\",\"rewardCode\":\"$code\"}"

                val r = RequestManager.requestString("mtop.tmall.farm.orchard.team.rewardTeamIntimacy", claimReq, version = "1.0")
                val cJson = try { JSONObject(r) } catch (_: Throwable) { null }
                val cData = cJson?.optJSONObject("data")
                val cEc = cData?.optString("errorCode", "") ?: ""
                val isRepeat = cEc.contains("REPEAT", true) || r.contains("NoSuchIntimacyRewardError") || r.contains("IntimacyRewardNotAvailableError")
                val isSuccess = cEc.equals("success", true) || cData?.optBoolean("isSuccess", false) == true
                val isGatewaySuccessEmptyData = cJson != null && r.contains("SUCCESS") && !r.contains("FAIL") && (cData == null || cData.length() == 0)

                if (isSuccess && !isRepeat) {
                    Status.setFlagToday(key)
                    val fertNum = cData?.optString("fertilizerNum", cData.optString("amount", "")) ?: ""
                    val fertStr = if (fertNum.isNotEmpty()) "，响应数量: $fertNum" else ""
                    logFarm("✅ 农场·家庭亲密度[$code] 领取响应成功$fertStr，实际到账以淘宝明细为准")
                } else if (isRepeat) {
                    Status.setFlagToday(key)
                    logFarm("ℹ️ 农场·家庭亲密度[$code] 今日已领取过(无需重复领取)")
                } else if (isGatewaySuccessEmptyData) {
                    pendingVerifyCodes.add(code)
                    logFarm("🌱 农场·家庭亲密度[$code] 领取请求已提交，等待只读复查确认")
                } else {
                    logFarmFailure("亲密度领取反馈[$code]: " + (if (r.length > 80) r.substring(0, 80) else r))
                }

                delay(1200L)

            } catch (t: Throwable) {

                if (t is kotlinx.coroutines.CancellationException) throw t
                logFarmError("亲密度领取异常[$code]: ${t.message}")

            }

        }

        if (pendingVerifyCodes.isNotEmpty() && !RequestManager.isCircuitOpen()) {
            try {
                val verifyResp = RequestManager.requestString("mtop.tmall.farm.orchard.team.getTeamTaskInfo", "{\"sceneCode\":\"FUGUO\"}", version = "1.0")
                val verifyList = if (verifyResp.contains("SUCCESS")) {
                    JSONObject(verifyResp).optJSONObject("data")?.optJSONArray("rewardList")
                } else null
                val rewardedCodes = HashSet<String>()
                if (verifyList != null) {
                    for (i in 0 until verifyList.length()) {
                        val rw = verifyList.optJSONObject(i) ?: continue
                        if (rw.optBoolean("hasRewarded", false)) {
                            rw.optString("rewardCode", "").takeIf { it.isNotEmpty() }?.let(rewardedCodes::add)
                        }
                    }
                }
                for (code in pendingVerifyCodes) {
                    if (code in rewardedCodes) {
                        Status.setFlagToday("farm::team::$code")
                        logFarm("✅ 农场·家庭亲密度[$code] 服务端复查确认已领取，$ACTUAL_CREDIT_NOTICE")
                    } else {
                        logFarmFailure("亲密度领取复查未确认[$code]")
                    }
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                logFarmFailure("亲密度领取复查异常: ${t.message}")
            }
        }

    }



    /**

     * 芭芭农场集肥料任务执行流程 (场景 5387 主集肥料面板 + 8773 签到)

     */

    private suspend fun execFarmTasks() {

        logFarm("🌱 农场——集肥料·自动做任务启动——")



        // 1. 处理辅助场景 8773 (签到)
        TaskTurnGate.withTurn("farm") { processScene8773() }

        // 2. 处理主场景 5387 (核心集肥料面板，21项任务)
        if (!RequestManager.isCircuitOpen()) {
            processScene5387()
        }

    }



    /**

     * 处理辅助场景 8773 (立即签到)

     */

    private suspend fun processScene8773() {

        val sKey = "farm::sign::8773::83603"

        if (Status.hasFlagToday(sKey)) return



        try {

            val req = "{\"sceneId\":\"8773\"}"

            val resp = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", req, version = "1.0")

            if (!resp.contains("SUCCESS") || !resp.contains("model")) {
                logFarmFailure("农场签到场景查询失败或缺少任务列表")
                return
            }



            val data = JSONObject(resp).optJSONObject("data") ?: run { logFarmFailure("农场签到场景缺少数据"); return }

            val model = data.optJSONArray("model") ?: run { logFarmFailure("农场签到场景缺少任务列表"); return }



            val todaySkippedTitles = mutableListOf<String>()
        val todayExtCallbackTitles = mutableListOf<String>()
        val todayDoneTitles = mutableListOf<String>()
        val farmJumpMode = JumpExecutionMode.fromCode(BaseModel.jumpExecutionMode.value)
        val quickReturn = BaseModel.externalCallbackQuickReturn.value
        val deferredExternalJumps = mutableListOf<Pair<String, suspend () -> Unit>>()

        for (i in 0 until model.length()) {

                val item = model.getJSONObject(i)

                val params = item.optJSONObject("taskParams") ?: continue

                val did = params.optString("deliveryId", "")

                val taskType = item.optString("taskType", "")



                if (taskType == "system_task_sign" || did == "83603") {

                    val account = UserMap.currentUid.orEmpty()
                    val journal = ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
                    if (account.isBlank() || journal == null) {
                        logFarmFailure("农场果园签到待核实记录不可用，未发送请求")
                        return
                    }

                    val prog = item.optJSONObject("progress")

                    val times = prog?.optInt("times", 0) ?: 0

                    val maxTimes = prog?.optInt("maxTimes", 1) ?: 1

                    if (times >= maxTimes) {

                        Status.setFlagToday(sKey)

                        if (prog != null && prog.has("times") && prog.has("maxTimes") && maxTimes > 0) {
                            journal.resolveForActiveRun(account, "farm-sign", "8773", did)
                        }

                        logFarm("🌱 农场果园签到: 今日已完成 ✅")

                        break

                    }



                    if (Status.hasFlagToday("farm::reject::8773::$did")) {
                        logFarm("ℹ️ 农场果园签到今日已跳过（服务端未开放/未领取）")
                        break
                    }
                    if (RequestManager.isCircuitOpen()) return

                    logFarm("🌱 农场果园签到中...")

                    if (!journal.tryBegin(account, "farm-sign", "8773", did)) {
                        logFarmFailure("农场果园签到存在待核实记录或存储不可用，未发送点击和结算")
                        return
                    }

                    var curParams = JSONObject(params.toString())
                    val cReq = JSONObject().apply {
                        put("sceneId", "8773")
                        put("deliveryId", did)
                        put("implId", curParams.optString("implId", ""))
                        put("fromToken", curParams.optString("fromToken", ""))
                        put("from", "page")
                    }

                    RequestManager.requestString("mtop.taobao.pentaprism.scene.reportClick", cReq.toString(), version = "1.0")

                    val qReq = JSONObject().apply {
                        put("deliveryId", did)
                        put("hd_from_id", curParams.optString("activityId", "100085"))
                        put("implId", curParams.optString("implId", ""))
                        put("fromToken", curParams.optString("fromToken", ""))
                        put("sceneId", "8773")
                        put("from", "page")
                        put("isReportExposure", "true")
                    }
                    val qResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.queryItem", qReq.toString(), version = "1.0", needEcode = true)
                    val qData = try { JSONObject(qResp).optJSONObject("data") } catch (_: Throwable) { null }
                    queryItemModel(qData, did)?.optJSONObject("taskParams")?.let { refreshed ->
                        curParams = mergeTaskParams(curParams, refreshed)
                    }

                    val tReq = JSONObject().apply {
                        put("activityId", curParams.optString("activityId", "100085"))
                        put("deliveryId", did)
                        put("implId", curParams.optString("implId", ""))
                        put("fromToken", curParams.optString("fromToken", ""))
                        put("sceneId", "8773")
                        put("from", "page")
                        put("asac", AsacManager.latestAsac)
                        put("awardIndex", curParams.optString("awardIndex", "1"))
                        put("samplingRate", curParams.optString("samplingRate", "10"))
                        put("bizCode", "farm")
                        put("subBizCode", "orchard")
                    }

                    val tResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.trigger", tReq.toString(), version = "1.0")
                    if (tResp.isBlank() && RequestManager.wasLastRequestUnsentNetworkError()) {
                        journal.resolveForActiveRun(account, "farm-sign", "8773", did)
                        logFarmFailure("农场果园签到：网络不可用(${RequestManager.lastResponseRetCode()})，请求未发出")
                        break
                    }
                    val tJson = try { JSONObject(tResp) } catch (_: Throwable) { null }
                    val tData = tJson?.optJSONObject("data")
                    val ec = tData?.optString("errorCode", "") ?: ""
                    val isRepeat = ec.contains("repeat", true) || tResp.contains("AWARD_REPEAT") || ec.contains("idempotent")
                    val isSuccess = (ec.equals("success", true) || tData?.optBoolean("isSuccess", false) == true) && !isRepeat

                    if (isSuccess) {
                        Status.setFlagToday(sKey)
                        journal.resolveForActiveRun(account, "farm-sign", "8773", did)
                        val settled = RewardReceiptExtractor.extractSettledFromResponse(tResp, did, "肥料")
                        settled?.numericAmount?.let { sessionConfirmedFertilizer += it }
                        logFarm("✅ 农场果园立即签到请求成功，${RewardReceiptExtractor.formatSettlementTail(settled)}")
                    } else if (isRepeat) {
                        Status.setFlagToday(sKey)
                        journal.resolveForActiveRun(account, "farm-sign", "8773", did)
                        logFarm("ℹ️ 农场果园签到: 今日已完成过(无需重复签到) ✅")
                    } else if (ec.equals("user_task_not_get", true)) {
                        Status.setFlagToday("farm::reject::8773::$did")
                        journal.resolveForActiveRun(account, "farm-sign", "8773", did)
                        logFarm("ℹ️ 农场果园签到：服务端提示尚未领取任务（user_task_not_get），今日跳过")
                    } else {
                        logFarmFailure("农场果园签到响应未确认")
                    }

                    break

                }

            }

        } catch (e: Throwable) {

            if (e is kotlinx.coroutines.CancellationException) throw e
            logFarmFailure("辅助场景签到检查异常: ${e.message}")

        }

    }



    /**

     * 处理芭芭农场核心任务场景 5387 (主集肥料面板)

     */

    private suspend fun processScene5387() {

        val extendParams = JSONObject().apply {

            put("SCENEWIDGET-ISSUPPORT", "true")

            put("isIconSupport", "true")

            put("isIconAddButtonShowing", "true")

            put("hd_from", "tmall_farm_shouye")

        }

        val req = JSONObject().apply {

            put("sceneId", "5387")

            put("asac", AsacManager.latestAsac)

            put("extendParams", extendParams.toString())

        }

        val resp = TaskTurnGate.withTurn("farm") {
            RequestManager.requestString("mtop.taobao.pentaprism.scene.query", req.toString(), version = "1.0")
        }

        if (!resp.contains("SUCCESS") || !resp.contains("model")) {

            logFarmError("芭芭农场任务面板查询失败")

            return

        }



        val data = JSONObject(resp).optJSONObject("data") ?: run { logFarmFailure("农场任务面板缺少数据"); return }

        val model = data.optJSONArray("model") ?: run { logFarmFailure("农场任务面板缺少任务列表"); return }

        val totalTasks = model.length()
        logFarm("📋 芭芭农场任务面板: 发现 $totalTasks 个任务项:")
        for (idx in 0 until totalTasks) {
            val taskItem = model.getJSONObject(idx)
            val p = taskItem.optJSONObject("taskParams") ?: JSONObject()
            val tdid = p.optString("deliveryId", taskItem.optString("id", ""))
            val ass = taskItem.optJSONObject("assets") ?: JSONObject()
            val rTitle = ass.optString("title", ass.optString("desc", tdid))
            val tTitle = if (rTitle.isBlank()) tdid else rTitle
            val tType = taskItem.optString("taskType", "")
            val aType = ass.optString("actionType", p.optString("actionType", ""))
            val prog = taskItem.optJSONObject("progress")
            val tTimes = prog?.optInt("times", 0) ?: 0
            val tMax = prog?.optInt("maxTimes", 1) ?: 1
            val tReach = prog?.optBoolean("reachLimit", false) ?: (tTimes >= tMax)
            val statStr = if (tReach || tTimes >= tMax) "已完成($tTimes/$tMax)" else "待执行($tTimes/$tMax)"
            logFarm("  [${idx + 1}/$totalTasks] $tTitle | did=$tdid | taskType=$tType | actionType=$aType | 进度: $statStr")
        }



        val todaySkippedTitles = mutableListOf<String>()
        val todayExtCallbackTitles = mutableListOf<String>()
        val todayDoneTitles = mutableListOf<String>()
        val farmJumpMode = JumpExecutionMode.fromCode(BaseModel.jumpExecutionMode.value)
        val quickReturn = BaseModel.externalCallbackQuickReturn.value
        val deferredExternalJumps = mutableListOf<Pair<String, suspend () -> Unit>>()

        for (i in 0 until model.length()) {

            if (RequestManager.isCircuitOpen()) break
            val item = model.getJSONObject(i)

            val params = item.optJSONObject("taskParams") ?: continue

            val did = params.optString("deliveryId", "")

            if (did.isEmpty()) continue



            val assets = item.optJSONObject("assets") ?: JSONObject()

            val rawTitle = assets.optString("title", did)

            val title = if (rawTitle.isBlank()) did else rawTitle

            val taskType = item.optString("taskType", "")

            val actionType = assets.optString("actionType", params.optString("actionType", ""))

            val action = assets.optString("action", "")



            val progress = item.optJSONObject("progress")

            val times = progress?.optInt("times", 0) ?: 0

            val maxTimes = progress?.optInt("maxTimes", 1) ?: 1

            val reachLimit = progress?.optBoolean("reachLimit", false) ?: (times >= maxTimes)

            val isAutoAward = item.optBoolean("autoAward", false) ||
                    params.optBoolean("autoAward", false) ||
                    params.optString("autoAward", "") == "true"
            val stat = progress?.optString("status", "") ?: ""
            if (farmTaskAward.value && !isAutoAward && (stat == "AWARDING" || item.optBoolean("complete", false))) {
                claimFarmAward("5387", did, title, params)
            }

            if (reachLimit || times >= maxTimes) {

                continue

            }



            val extKey = "farm::ext_callback::5387::$did"
            val rkey = "farm::reject::5387::$did"
            val itemAndroidApp = assets.optJSONObject("extra")?.optString("androidAppName", "") ?: ""
            val itemAssetsType = assets.optString("type", "")
            val itemDesc = assets.optString("desc", "")
            val itemProto = JumpTaskPolicy.classify(taskType, actionType, action, title, itemAndroidApp, itemAssetsType)
            val isExtCb = itemProto == JumpProtocol.EXTERNAL_CALLBACK_SWITCH
            val useFakeForItem = JumpTaskPolicy.shouldUseFakeJump(itemProto, farmJumpMode, quickReturn, title, itemDesc)

            if (Status.hasFlagToday(extKey) && useFakeForItem) {
                todayExtCallbackTitles.add(title)
                continue
            }

            if (Status.hasFlagToday(rkey)) {
                if (isExtCb) {
                    if (useFakeForItem) {
                        todayExtCallbackTitles.add(title)
                        continue
                    }
                } else {
                    todaySkippedTitles.add(title)
                    continue
                }
            }

            if (Status.hasFlagToday("farm::done::5387::$did")) {
                todayDoneTitles.add(title)
                continue
            }



            // 0. 答题类任务判定 (对齐官方答题链路与本地随机兜底)

            val isAnswer = taskType.contains("answer") || taskType.contains("question") ||

                    actionType == "ANSWER" || actionType == "QUESTION" ||

                    title.contains("答题") || title.contains("问答") || title.contains("答卷")

            if (isAnswer) {
                TaskTurnGate.withTurn("farm") { executeFarmAnswerTask("5387", did, title, item, params) }
                continue
            }

            // 1. 礼包/签到任务判定
            val isSign = taskType == "task_sign" || taskType == "system_task_sign" || actionType == "SIGN" || title.contains("礼包") || title.contains("签到")
            if (isSign) {
                if (farmTaskAward.value) {
                    TaskTurnGate.withTurn("farm") { executeFarmSignTask("5387", did, title, params) }
                }
                continue
            }



            // 2. 统一准入判定（白名单准入 + 未知任务保守跳过）
            val farmDesc = item.optJSONObject("assets")?.optString("desc", "") ?: ""
            val farmAssetsMode = item.optString("assetsMode", "")
            val farmAndroidApp = item.optJSONObject("assets")?.optJSONObject("extra")?.optString("androidAppName", "") ?: ""
            val farmDecision = TaskAdmissionPolicy.evaluate(
                TaskAdmissionPolicy.Descriptor(
                    id = did,
                    title = title,
                    desc = farmDesc,
                    taskType = taskType,
                    actionType = actionType,
                    action = action,
                    assetsMode = farmAssetsMode,
                    androidAppName = farmAndroidApp
                ),
                TaskAdmissionPolicy.Switches(
                    allowBrowseSystem = farmTaskBrowse.value,
                    allowBrowseItem = farmTaskBrowse.value,
                    allowJump = farmTaskJump.value,
                    allowShare = farmTaskShare.value,
                    allowExternalApp = farmTaskExternal.value,
                    allowGame = farmTaskGame.value,
                    allowSign = farmTaskAward.value
                )
            )
            when (farmDecision.verdict) {
                TaskAdmissionPolicy.Verdict.SKIP_FILTERED -> {
                    logFarm("农场任务[$title] 跳过：${farmDecision.reason}")
                    continue
                }
                TaskAdmissionPolicy.Verdict.SKIP_UNKNOWN -> {
                    logFarm("❓ 未知农场任务[$title] 已保守跳过 | did=$did | taskType=$taskType | actionType=$actionType | assetsMode=$farmAssetsMode")
                    continue
                }
                TaskAdmissionPolicy.Verdict.ALLOW -> Unit
            }

            if (farmDecision.reason == "外部App跳转类") {
                val landingUrl = params.optString("landingUrl", "")
                    .ifEmpty { params.optJSONObject("extra")?.optString("landingUrl", "") ?: "" }
                    .ifEmpty { item.optJSONObject("assets")?.optJSONObject("extra")?.optString("landingUrl", "") ?: "" }
                val runner: suspend () -> Unit = {
                    executeFarmJumpTask(
                        sceneId = "5387",
                        did = did,
                        title = title,
                        action = action,
                        params = params,
                        isThirdParty = true,
                        landingUrl = landingUrl,
                        taskType = taskType,
                        actionType = actionType,
                        androidAppName = farmAndroidApp,
                        allowSkipByMode = true,
                        desc = farmDesc,
                        assetsType = itemAssetsType
                    )
                }
                if (JumpTaskPolicy.shouldDeferToEndOfRound(itemProto, farmJumpMode, quickReturn, title, farmDesc)) {
                    deferredExternalJumps.add(title to runner)
                } else {
                    TaskTurnGate.withTurn("farm") { runner() }
                }
                continue
            }

            // 5. 端内/阿里生态跳转类判定 (特价版/闲鱼/微博/双11等)
            val isInternalJump = action.startsWith("alipays://") ||
                    action.startsWith("taobaolite://") ||
                    action.startsWith("sinaweibo://") ||
                    action.contains("render.alipay.com") ||
                    taskType == "system_task_open" ||
                    taskType == "task_open" ||
                    (taskType == "task_jump" && (title.contains("去") || title.contains("打开") || title.contains("来汽车之家") || title.contains("逛逛") || title.contains("领现金") || title.contains("领福利")))

            if (isInternalJump) {
                if (farmTaskJump.value) {
                    val runner: suspend () -> Unit = {
                        executeFarmJumpTask(
                            sceneId = "5387",
                            did = did,
                            title = title,
                            action = action,
                            params = params,
                            taskType = taskType,
                            actionType = actionType,
                            androidAppName = farmAndroidApp,
                            allowSkipByMode = true,
                            desc = farmDesc,
                            assetsType = itemAssetsType
                        )
                    }
                    if (JumpTaskPolicy.shouldDeferToEndOfRound(itemProto, farmJumpMode, quickReturn, title, farmDesc)) {
                        deferredExternalJumps.add(title to runner)
                    } else {
                        TaskTurnGate.withTurn("farm") { runner() }
                    }
                } else {
                    logFarm("农场任务[$title] 为端内跳转类，已由设置关闭 (跳过)")
                }
                continue
            }

            // 3. 浏览与商品搜索类任务 (含多轮 1/5 循环刷满)
            if (farmTaskBrowse.value) {
                TaskTurnGate.withTurn("farm") { executeFarmBrowseTask("5387", did, title, times, maxTimes, params) }
            } else {
                logFarm("农场任务[$title] 为浏览类，已由设置关闭 (跳过)")
            }

        }

        if (deferredExternalJumps.isNotEmpty() && !RequestManager.isCircuitOpen()) {
            logFarm("⚡ 静默任务已完成，开始执行轮末 ${deferredExternalJumps.size} 项端外快闪跳转...")
            for ((_, runner) in deferredExternalJumps) {
                if (RequestManager.isCircuitOpen()) break
                TaskTurnGate.withTurn("farm") { runner() }
            }
        }

        if (todayExtCallbackTitles.isNotEmpty()) {
            logFarm("ℹ️ 农场外部App跳转跳过(${todayExtCallbackTitles.size}项，需对方App端外回调，当前为虚假跳转不切出)：${todayExtCallbackTitles.joinToString("、")}")
        }
        if (todaySkippedTitles.isNotEmpty()) {
            logFarm("ℹ️ 农场今日已跳过(${todaySkippedTitles.size}项，服务端来源限制)：${todaySkippedTitles.joinToString("、")}")
        }
        if (todayDoneTitles.isNotEmpty()) {
            logFarm("ℹ️ 农场今日已完成(${todayDoneTitles.size}项，跳过重复执行)：${todayDoneTitles.joinToString("、")}")
        }

    }



    /**
     * 查询指定场景下特定任务的最新状态 (用于多轮任务刷新凭证与校验真实完成进度)
     */
    private suspend fun queryFarmTaskStatus(sceneId: String, did: String): JSONObject? {
        return try {
            val extendParams = JSONObject().apply {
                put("SCENEWIDGET-ISSUPPORT", "true")
                put("isIconSupport", "true")
                put("isIconAddButtonShowing", "true")
                put("hd_from", "tmall_farm_shouye")
            }
            val req = JSONObject().apply {
                put("sceneId", sceneId)
                put("asac", AsacManager.latestAsac)
                put("extendParams", extendParams.toString())
            }
            val resp = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", req.toString(), version = "1.0", needEcode = true)
            if (!resp.contains("SUCCESS") || !resp.contains("model")) return null
            val modelArr = JSONObject(resp).optJSONObject("data")?.optJSONArray("model") ?: return null
            for (i in 0 until modelArr.length()) {
                val item = modelArr.getJSONObject(i)
                val params = item.optJSONObject("taskParams")
                val tdid = params?.optString("deliveryId", item.optString("id", "")) ?: item.optString("id", "")
                if (tdid == did) {
                    return item
                }
                val subList = item.optJSONArray("subList")
                if (subList != null) {
                    for (j in 0 until subList.length()) {
                        val sub = subList.getJSONObject(j)
                        val sp = sub.optJSONObject("taskParams")
                        val sdid = sp?.optString("deliveryId", sub.optString("id", "")) ?: sub.optString("id", "")
                        if (sdid == did) {
                            return sub
                        }
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 浏览与搜索类任务 (支持多轮次 1/5 循环执行直到刷满上限)
     */
    internal suspend fun runSelectedBrowse(raw: String, sessionValid: () -> Boolean) {
        failures = TaskFailureSummary()
        check(sessionValid()) { "淘宝账号已变化，请重新查询" }
        val task = JSONObject(raw)
        val params = task.optJSONObject("taskParams") ?: error("任务参数不可用")
        val progress = task.optJSONObject("progress") ?: error("任务进度不可用")
        val scene = params.optString("sceneId", "5387").takeIf { it.matches(Regex("[0-9]{1,12}")) } ?: error("任务场景不可用")
        val id = params.optString("deliveryId", "")
        check(!Status.hasFlagToday("farm::reject::$scene::$id") && !Status.hasFlagToday("farm::done::$scene::$id")) { "任务已处理或处于保护状态，请先核对淘宝进度" }
        val title = task.optJSONObject("assets")?.optString("title", "").orEmpty()
        executeFarmBrowseTask(scene, id, title, progress.optInt("times", -1), progress.optInt("maxTimes", -1), params, sessionValid)
        failures.throwIfFailed()
    }

    internal suspend fun runSelectedJump(raw: String, sessionValid: () -> Boolean) {
        failures = TaskFailureSummary()
        check(sessionValid()) { "淘宝账号已变化，请重新查询" }
        val task = JSONObject(raw)
        val params = task.optJSONObject("taskParams") ?: error("任务参数不可用")
        val scene = params.optString("sceneId", "5387").takeIf { it.matches(Regex("[0-9]{1,12}")) } ?: error("任务场景不可用")
        val did = params.optString("deliveryId", "")
        check(did.isNotBlank()) { "任务条目标识不可用，请重新查询" }
        check(!Status.hasFlagToday("farm::reject::$scene::$did") && !Status.hasFlagToday("farm::done::$scene::$did")) {
            "任务已处理或处于保护状态，请先核对淘宝进度"
        }
        val assets = task.optJSONObject("assets")
        val title = assets?.optString("title", "").orEmpty()
        val action = assets?.optString("action", "").orEmpty()
        val landingUrl = params.optString("landingUrl", "")
            .ifEmpty { params.optJSONObject("extra")?.optString("landingUrl", "") ?: "" }
            .ifEmpty { assets?.optJSONObject("extra")?.optString("landingUrl", "") ?: "" }
        val androidAppName = assets?.optJSONObject("extra")?.optString("androidAppName", "") ?: ""
        val taskType = params.optString("taskType", "").ifBlank { task.optString("taskType", "") }
        val actionType = assets?.optString("actionType", "").orEmpty()
        val isThirdParty = FakeJumpCoordinator.isDispatchableExternalScheme(action) ||
            action.contains("goofish.com", ignoreCase = true) ||
            androidAppName.isNotEmpty() ||
            listOf("快手", "美团", "头条", "趣头条", "菜鸟", "百度", "闲鱼", "支付宝", "蚂蚁庄园").any { title.contains(it) }
        executeFarmJumpTask(
            sceneId = scene,
            did = did,
            title = title,
            action = action,
            params = params,
            isThirdParty = isThirdParty,
            landingUrl = landingUrl,
            taskType = taskType,
            actionType = actionType,
            androidAppName = androidAppName,
            allowSkipByMode = false
        )
        failures.throwIfFailed()
    }

    private suspend fun executeFarmBrowseTask(
        sceneId: String,
        did: String,
        title: String,
        startTimes: Int,
        maxTimes: Int,
        initialParams: JSONObject,
        sessionValid: () -> Boolean = { true }
    ) {
        if (!sessionValid()) { logFarmFailure("淘宝账号已变化，未执行所选任务"); return }
        var currentTimes = startTimes
        var currentParams = initialParams
        val remaining = maxTimes - currentTimes

        val pendingAccount = UserMap.currentUid.orEmpty()
        val pendingJournal = try {
            ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
        } catch (_: Throwable) { null }
        if (pendingAccount.isBlank() || pendingJournal == null) {
            logFarmFailure("农场任务[$title] 账号或待核实记录不可用，停止写入")
            return
        }
        if (pendingJournal.isPending(pendingAccount, "farm", sceneId, did)) {
            if (!sessionValid()) { logFarmFailure("淘宝账号已变化，停止复查"); return }
            val latest = queryFarmTaskStatus(sceneId, did)
            val p = latest?.optJSONObject("progress")
            val confirmed = D11CompletionStatus.fromProgress(
                if (p?.has("times") == true && !p.isNull("times")) p.optInt("times", -1) else null,
                if (p?.has("maxTimes") == true && !p.isNull("maxTimes")) p.optInt("maxTimes", -1) else null,
                latest?.optBoolean("complete", false) == true || p?.optBoolean("reachLimit", false) == true || p?.optString("status") == "COMPLETE"
            ) == D11CompletionStatus.COMPLETE
            if (confirmed) {
                if (pendingJournal.resolveForActiveRun(pendingAccount, "farm", sceneId, did)) {
                    logFarm("农场任务[$title] 服务端确认已完成，已解除待核实状态")
                } else {
                    logFarm("农场任务[$title] 服务端确认已完成（标记暂未解除，按完成处理）")
                }
            } else logFarmFailure("农场任务[$title] 上次结算待核实，停止重复提交")
            return
        }

        logFarm("🔍 农场任务开始[$title] (当前进度: $currentTimes/$maxTimes, 计划执行 $remaining 轮)")

        while (currentTimes < maxTimes) {
            if (!sessionValid()) { logFarmFailure("淘宝账号已变化，停止后续轮次"); break }
            if (RequestManager.isCircuitOpen()) break
            val round = currentTimes + 1
            Notify.updateTaskProgress("芭芭农场", "[$title] ($round/$maxTimes)")

            var implId = currentParams.optString("implId", "")
            var fromToken = currentParams.optString("fromToken", "")
            val activityId = currentParams.optString("activityId", "100085")

            try {
                // 1. reportClick (模拟点击)
                val clickReq = JSONObject().apply {
                    put("sceneId", sceneId)
                    put("deliveryId", did)
                    put("implId", implId)
                    put("fromToken", fromToken)
                    put("from", "page")
                }
                if (!sessionValid()) { logFarmFailure("淘宝账号已变化，停止任务"); break }
                RequestManager.requestString("mtop.taobao.pentaprism.scene.reportClick", clickReq.toString(), version = "1.0")
                if (RequestManager.isCircuitOpen()) {
                    if (RequestManager.isNetworkPaused()) {
                        logFarm("⏸️ 检测到断网暂停信号，暂不执行[$title]")
                    } else {
                        logFarmFailure("农场任务[$title] 请求熔断已打开，停止后续步骤")
                    }
                    break
                }

                // 2. 进入任务项并刷新本轮凭据。只做 reportClick + heartbeat 会缺失
                // 淘宝原生链路中的页面曝光与凭据刷新，后续 trigger 可能退化为异常结算。
                val originQueryId = currentParams.optString("originQueryId", "")
                val qItemReq = JSONObject().apply {
                    put("deliveryId", did)
                    put("hd_from_id", activityId)
                    put("implId", implId)
                    put("fromToken", fromToken)
                    put("sceneId", sceneId)
                    put("from", "page")
                    if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
                    put("isReportExposure", "true")
                }
                if (!sessionValid()) { logFarmFailure("淘宝账号已变化，停止任务"); break }
                val qItemResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.queryItem", qItemReq.toString(), version = "1.0", needEcode = true)
                if (!sessionValid()) { logFarmFailure("淘宝账号已变化，停止处理任务回执"); break }
                if (qItemResp.isBlank()) {
                    val code = RequestManager.lastResponseRetCode() ?: "空响应"
                    logFarmFailure("农场任务[$title] 查询任务项无响应($code)，本轮停止")
                    break
                }
                val sourceRejected = qItemResp.contains("REQUEST_SOURCE_REJECT", ignoreCase = true)
                val credentialFailure = AsacManager.isCredentialFailure(qItemResp)
                if (sourceRejected || credentialFailure) {
                    Status.setFlagToday("farm::reject::$sceneId::$did")
                    if (credentialFailure) {
                        AsacManager.reportCredentialFailure(
                            ApplicationHook.appContext, "farm::$sceneId::$did", "queryItem: $title"
                        )
                    }
                    logFarmFailure("农场任务[$title] 页面凭据被拒，本轮不再发送心跳与结算请求")
                    break
                }
                val qItemData = try {
                    JSONObject(qItemResp).optJSONObject("data")
                } catch (_: Throwable) {
                    null
                }
                val qItemParams = queryItemModel(qItemData, did)?.optJSONObject("taskParams")
                if (qItemParams != null) {
                    currentParams = mergeTaskParams(currentParams, qItemParams)
                    implId = currentParams.optString("implId", implId)
                    fromToken = currentParams.optString("fromToken", fromToken)
                }

                // 3. 发送真实浏览心跳（对齐淘宝原生：reportClick -> queryItem -> 心跳停留 -> 单次结算 trigger）
                val dwellSec = RandomUtil.nextInt(16, 20)
                when (BrowseHeartbeat.sendHeartbeatsWithOutcome(
                    durationSec = dwellSec,
                    asac = AsacManager.latestAsac,
                    title = title,
                    bizCode = "farm",
                    sessionValid = sessionValid
                )) {
                    BrowseHeartbeat.HeartbeatOutcome.OK -> Unit
                    BrowseHeartbeat.HeartbeatOutcome.SESSION_CHANGED -> {
                        logFarmFailure("淘宝账号已变化，停止任务")
                        break
                    }
                    BrowseHeartbeat.HeartbeatOutcome.NETWORK_ERROR -> {
                        logFarmFailure("农场任务[$title] 浏览心跳遇到网络异常，本轮不发送结算请求（未加入今日黑名单）")
                        break
                    }
                    BrowseHeartbeat.HeartbeatOutcome.REJECTED -> {
                        Status.setFlagToday("farm::reject::$sceneId::$did")
                        logFarmFailure("农场任务[$title] 心跳未通过，本轮不发送结算请求")
                        break
                    }
                }

                // 3. trigger 结算发奖 (NonCancellable 原子段保护)
                if (!sessionValid()) { logFarmFailure("淘宝账号已变化，未提交结算"); break }
                var pendingBlocked = false
                var lastTrigResp = ""
                val (isSuccess, isIdempotent, isReject, isLimit, errorCode, errorMsg) = withContext(NonCancellable) {
                    val trigReq = JSONObject().apply {
                        put("activityId", activityId)
                        put("deliveryId", did)
                        put("implId", implId)
                        put("fromToken", fromToken)
                        put("sceneId", sceneId)
                        put("from", "page")
                        put("asac", AsacManager.latestAsac)
                        put("awardIndex", currentParams.optString("awardIndex", "1"))
                        put("samplingRate", currentParams.optString("samplingRate", "10"))
                        put("bizCode", "farm")
                        put("subBizCode", "orchard")
                        put("isReportExposure", true)
                    }

                    if (!sessionValid() || !pendingJournal.tryBegin(pendingAccount, "farm", sceneId, did)) {
                        pendingBlocked = true
                        return@withContext FarmTriggerResult(false, false, false, false, "pending", "")
                    }
                    if (!sessionValid()) {
                        pendingBlocked = true
                        return@withContext FarmTriggerResult(false, false, false, false, "account_changed", "")
                    }
                    val trigResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.trigger", trigReq.toString(), version = "1.0", needEcode = true)
                    lastTrigResp = trigResp
                    if (!sessionValid()) {
                        pendingBlocked = true
                        return@withContext FarmTriggerResult(false, false, false, false, "account_changed", "")
                    }
                    if (BusinessReceipt.isConfirmed(trigResp)) {
                        val saved = SettlementEvidenceStore.recordForActiveRun(
                            ApplicationHook.appContext?.filesDir, pendingAccount, "farm", sceneId, did,
                            true, false, System.currentTimeMillis()) {
                            ApplicationHook.classLoader?.let { com.mangi.taotaosign.hook.AccountProbe.consistentUser(it) }
                        }
                        if (!saved) logFarm("⚠️ 结算证据未保存，到账请在淘宝明细核对")
                    }
                    val trigJson = try { JSONObject(trigResp) } catch (_: Throwable) { null }
                    val dataObj = trigJson?.optJSONObject("data")
                    val ec = dataObj?.optString("errorCode", "") ?: ""
                    val em = dataObj?.optString("errorMsg", "") ?: ""

                    val succ = (ec.equals("success", ignoreCase = true) || trigResp.contains("\"errorCode\":\"success\"")) &&
                            !ec.contains("idempotent") && !trigResp.contains("IDEMPOTENT_SELECT_ERROR")
                    val idemp = ec.contains("idempotent") || trigResp.contains("IDEMPOTENT_SELECT_ERROR")
                    val rej = trigResp.contains("REQUEST_SOURCE_REJECT") || ec == "request_auth_failed" || ec == "client_request_forbidden"
                    val lim = ec.contains("reach_upper_limit") || trigResp.contains("REACH_UPPER_LIMIT")

                    if (succ) {
                        val settled = RewardReceiptExtractor.extractSettledFromResponse(trigResp, did, "肥料")
                        settled?.numericAmount?.let { sessionConfirmedFertilizer += it }
                        logFarm("✅ 农场任务[$title] 第 $round 轮结算成功，${RewardReceiptExtractor.formatSettlementTail(settled)}")
                    }
                    FarmTriggerResult(succ, idemp, rej, lim, ec, em)
                }

                if (pendingBlocked) {
                    logFarmFailure(if (errorCode == "account_changed") "农场任务[$title] 账号变化，保留待核实记录，请勿重复提交" else "农场任务[$title] 待核实记录无法创建或已有记录，未发送结算")
                    break
                }
                if (isSuccess) {
                    if (CoinProgressReview.classify(lastTrigResp, did, currentTimes) == CoinProgressReview.Result.COMPLETE) {
                        if (!pendingJournal.resolveForActiveRun(pendingAccount, "farm", sceneId, did)) {
                            logFarmFailure("农场任务[$title] 已复查但待核实记录无法解除，停止后续轮次")
                            break
                        }
                        Status.setFlagToday("farm::done::$sceneId::$did")
                        logFarm("✅ 农场任务[$title] 服务端已确认全部达成")
                        break
                    }

                    // 刷新下轮任务凭证与真实进度 (必须通过 scene.query 重新拉取服务端最新 implId/fromToken)
                    if (!sessionValid()) { logFarmFailure("淘宝账号已变化，保留待核实记录"); break }
                    val latestItem = queryFarmTaskStatus(sceneId, did)
                    if (!sessionValid()) { logFarmFailure("淘宝账号已变化，保留待核实记录"); break }
                    if (latestItem != null) {
                        val prog = latestItem.optJSONObject("progress")
                        val serverTimes = if (prog?.has("times") == true && !prog.isNull("times")) prog.optInt("times", -1) else -1
                        val serverReach = prog?.optBoolean("reachLimit", false) == true || prog?.optString("status") == "COMPLETE" || latestItem.optBoolean("complete", false)

                        if (!serverReach && serverTimes <= currentTimes) {
                            logFarmFailure("农场任务[$title] 服务端进度未确认增加，保留待核实状态")
                            break
                        }
                        if (!pendingJournal.resolveForActiveRun(pendingAccount, "farm", sceneId, did)) {
                            logFarmFailure("农场任务[$title] 已复查但待核实记录无法解除，停止后续轮次")
                            break
                        }
                        if (serverTimes >= 0) currentTimes = serverTimes

                        if (serverReach || serverTimes >= maxTimes) {
                            Status.setFlagToday("farm::done::$sceneId::$did")
                            logFarm("✅ 农场任务[$title] 服务端已确认全部达成 ($serverTimes/$maxTimes)")
                            break
                        }

                        val nextParams = latestItem.optJSONObject("taskParams")
                        val nextImpl = nextParams?.optString("implId", "") ?: ""
                        if (nextParams != null && nextImpl.isNotEmpty() && nextImpl != implId) {
                            currentParams = nextParams
                            currentTimes = serverTimes
                        } else {
                            // 未获得下一轮新凭证，避免重复发送旧凭证导致幂等拦截
                            logFarm("ℹ️ 农场任务[$title] 已完成 $currentTimes 轮，暂无下一轮新凭证，结束本项")
                            break
                        }
                    } else {
                        var removedComplete = false
                        if (currentTimes + 1 >= maxTimes) {
                            val sceneReq = JSONObject().apply {
                                put("sceneId", sceneId)
                                put("from", "page")
                                val curAsac = AsacManager.latestAsac
                                if (curAsac.isNotEmpty()) put("asac", curAsac)
                            }
                            val sceneResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", sceneReq.toString(), version = "1.0", needEcode = true)
                            if (CoinProgressReview.classifyWithListRemoval(sceneResp, did, currentTimes, maxTimes) == CoinProgressReview.Result.COMPLETE) {
                                if (pendingJournal.resolveForActiveRun(pendingAccount, "farm", sceneId, did)) {
                                    Status.setFlagToday("farm::done::$sceneId::$did")
                                    logFarm("✅ 农场任务[$title] 服务端已确认全部达成（已移出待办列表）")
                                } else {
                                    logFarmFailure("农场任务[$title] 已复查但待核实记录无法解除，停止后续轮次")
                                }
                                removedComplete = true
                            }
                        }
                        if (removedComplete) break
                        logFarmFailure("农场任务[$title] 无法刷新最新状态，安全退出")
                        break
                    }
                    TaskDelays.waitBetween(category = false, minimumMs = 6000L)
                } else if (isIdempotent) {
                    // 单段任务可能在开始 trigger 时就已推进本轮进度，导致结算 trigger 返回幂等重复；通过只读复查确认真实进度并清理待核实标记。
                    val latestItem = if (sessionValid()) queryFarmTaskStatus(sceneId, did) else null
                    val prog = latestItem?.optJSONObject("progress")
                    val serverTimes = if (prog?.has("times") == true && !prog.isNull("times")) prog.optInt("times", -1) else -1
                    val serverReach = prog?.optBoolean("reachLimit", false) == true || prog?.optString("status") == "COMPLETE" || latestItem?.optBoolean("complete", false) == true
                    if (latestItem != null && (serverReach || serverTimes > currentTimes)) {
                        pendingJournal.resolveForActiveRun(pendingAccount, "farm", sceneId, did)
                        if (serverTimes >= 0) currentTimes = serverTimes
                        logFarm("✅ 农场任务[$title] 第 $round 轮经服务端复查已推进 ($currentTimes/$maxTimes)，$ACTUAL_CREDIT_NOTICE")
                        if (serverReach || currentTimes >= maxTimes) {
                            Status.setFlagToday("farm::done::$sceneId::$did")
                            break
                        }
                        val nextParams = latestItem.optJSONObject("taskParams")
                        val nextImpl = nextParams?.optString("implId", "") ?: ""
                        if (nextParams != null && nextImpl.isNotEmpty() && nextImpl != implId) {
                            currentParams = nextParams
                            TaskDelays.waitBetween(category = false, minimumMs = 6000L)
                            continue
                        }
                        logFarm("ℹ️ 农场任务[$title] 已完成 $currentTimes 轮，暂无下一轮新凭证，结束本项")
                        break
                    }
                    logFarmFailure("⚠️ 农场任务[$title] 第 $round 轮遇到幂等重复拦截(不可重复提交旧凭证)，结束本项后续轮次")
                    break
                } else if (isReject) {
                    Status.setFlagToday("farm::reject::$sceneId::$did")
                    // 铁律 2：单任务被拒不碰全局 asac，仅累计凭据级失败，多任务同时失效才重置
                    AsacManager.reportCredentialFailure(
                        ApplicationHook.appContext, "farm::$sceneId::$did", "$title ($errorCode)"
                    )
                    logFarmFailure("⚠️ 农场任务[$title] 来源被拒(受宿主安全策略限制)，今日跳过")
                    break
                } else if (isLimit) {
                    Status.setFlagToday("farm::done::$sceneId::$did")
                    pendingJournal.resolveForActiveRun(pendingAccount, "farm", sceneId, did)
                    logFarm("🎯 农场任务[$title] 已达今日上限(REACH_UPPER_LIMIT)，按完成处理")
                    break
                } else if (errorCode.contains("FROM_FILTER_NOT_HIT", ignoreCase = true) ||
                    errorMsg.contains("FROM_FILTER_NOT_HIT", ignoreCase = true)
                ) {
                    Status.setFlagToday("farm::reject::$sceneId::$did")
                    pendingJournal.resolveForActiveRun(pendingAccount, "farm", sceneId, did)
                    logFarm("ℹ️ 农场任务[$title] 服务端来源过滤限制(FROM_FILTER_NOT_HIT)，今日跳过")
                    break
                } else {
                    if (errorCode.isBlank() && errorMsg.isBlank() && RequestManager.wasLastRequestUnsentNetworkError()) {
                        pendingJournal.resolveForActiveRun(pendingAccount, "farm", sceneId, did)
                        logFarmFailure("农场任务[$title] 第 $round 轮结算请求因网络不可用(${RequestManager.lastResponseRetCode()})未发出")
                    } else {
                        logFarmFailure("农场任务[$title] 第 $round 轮未完成: $errorCode ($errorMsg)")
                    }
                    break
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                logFarmError("农场任务[$title] 执行异常: ${e.message}")
                break
            }
        }
    }



        /**

     * 跳转类任务模拟 (根据实机逆向捕获的真实三步协议链路执行，无需点击屏幕)

     * Step 1: queryItem (带 sceneId, deliveryId, implId, fromToken, originQueryId, from="page", hd_from_id)

     * Step 2: 模拟停留 5.2 秒

     * Step 3: trigger (带 sceneId, deliveryId, implId, fromToken, originQueryId, from="page", hd_from_id, asac, awardExtra="undefined")

     */

    /**
     * 执行外部/端内跳转类任务 (支持真实 Activity 拉起第三方应用自动返回 + 协议全链路)
     */
    private suspend fun executeFarmJumpTask(
        sceneId: String,
        did: String,
        title: String,
        action: String,
        params: JSONObject,
        isThirdParty: Boolean = false,
        landingUrl: String = "",
        taskType: String = "",
        actionType: String = "",
        androidAppName: String = "",
        allowSkipByMode: Boolean = true,
        desc: String = "",
        assetsType: String = ""
    ) {
        val rkey = "farm::reject::$sceneId::$did"
        if (Status.hasFlagToday(rkey)) return

        var currentParams = JSONObject(params.toString())
        var curImplId = currentParams.optString("implId", "")
        var curFromToken = currentParams.optString("fromToken", "")
        val activityId = params.optString("activityId", "100085")
        val originQueryId = Regex("""originQueryId=([a-zA-Z0-9]+)""").find(action)?.groupValues?.get(1)
            ?: params.optString("originQueryId", "").ifEmpty {
                java.util.UUID.randomUUID().toString().replace("-", "").take(26)
            }

        // 变量模板动态解析
        val resolvedAction = action
            .replace(":fromToken:", curFromToken)
            .replace(":sceneId:", sceneId)
            .replace(":deliveryId:", did)
            .replace(":implId:", curImplId)
            .replace(":activityId:", activityId)

        val resolvedLandingUrl = landingUrl
            .replace(":fromToken:", curFromToken)
            .replace(":sceneId:", sceneId)
            .replace(":deliveryId:", did)
            .replace(":implId:", curImplId)
            .replace(":activityId:", activityId)

        val jumpMode = JumpExecutionMode.fromCode(BaseModel.jumpExecutionMode.value)
        val protocol = JumpTaskPolicy.classify(
            taskType = taskType,
            actionType = actionType,
            action = resolvedAction,
            title = title,
            androidAppName = androidAppName,
            assetsType = assetsType
        )
        if (allowSkipByMode && JumpTaskPolicy.shouldSkip(protocol, jumpMode)) {
            logFarm("ℹ️ 农场跳转任务[$title] 需第三方App端外回调，已按「${jumpMode.label}」策略跳过")
            return
        }

        val displayAction = if (resolvedAction.length > 70) resolvedAction.take(70) + "..." else resolvedAction
        logFarm("🚀 农场跳转任务[$title] (目标: $displayAction)")
        Log.capture("[SPY-JUMP] 农场跳转任务 did=$did [$title] -> $resolvedAction")

        try {
            // 1. reportClick (官方链路第一步：激活并上报点击事件)
            val clickReq = JSONObject().apply {
                put("sceneId", sceneId)
                put("deliveryId", did)
                put("implId", curImplId)
                put("fromToken", curFromToken)
                put("from", "page")
            }
            RequestManager.requestString("mtop.taobao.pentaprism.scene.reportClick", clickReq.toString(), version = "1.0", needEcode = true)

            // 2. queryItem (官方链路第二步：拉取最新任务状态与凭证，避免旧implId导致鉴权失败)
            val queryItemReq = JSONObject().apply {
                put("deliveryId", did)
                put("hd_from_id", activityId)
                put("implId", curImplId)
                put("fromToken", curFromToken)
                put("sceneId", sceneId)
                put("from", "page")
                if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
                put("isReportExposure", "true")
            }
            val qResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.queryItem", queryItemReq.toString(), version = "1.0", needEcode = true)
            val sourceRejected = qResp.contains("REQUEST_SOURCE_REJECT", ignoreCase = true)
            val credentialFailure = AsacManager.isCredentialFailure(qResp)
            if (sourceRejected || credentialFailure) {
                Status.setFlagToday(rkey)
                if (credentialFailure) {
                    AsacManager.reportCredentialFailure(
                        ApplicationHook.appContext, "farm::jump::$sceneId::$did", "queryItem: $title"
                    )
                }
                logFarmFailure("农场跳转任务[$title] 页面凭据被拒，本轮不发送结算请求")
                return
            }
            val qData = try { JSONObject(qResp).optJSONObject("data") } catch (_: Throwable) { null }
            val qModel = queryItemModel(qData, did)
            val qParams = qModel?.optJSONObject("taskParams")
            if (qParams != null) {
                currentParams = mergeTaskParams(currentParams, qParams)
                val newImpl = qParams.optString("implId", "")
                val newToken = qParams.optString("fromToken", "")
                if (newImpl.isNotEmpty()) curImplId = newImpl
                if (newToken.isNotEmpty()) curFromToken = newToken
            }
            val qProg = qModel?.optJSONObject("progress")
            if (qProg?.optBoolean("reachLimit", false) == true || qModel?.optBoolean("complete", false) == true) {
                Status.setFlagToday("farm::done::$sceneId::$did")
                logFarm("🎯 农场跳转任务[$title] 服务端已确认完成或达成上限")
                return
            }

            if (protocol == JumpProtocol.XIANYU_LANDING_JUMP) {
                try {
                    RequestManager.requestString(
                        "mtop.taobao.idle.growth.external.action.record",
                        JumpTaskPolicy.buildXianyuActionRecord(resolvedAction, "farm"),
                        version = "1.0",
                        needEcode = true
                    )
                } catch (_: Throwable) {}
            }

            // 3. 执行跳转与停留：按跳转执行策略与端外快闪开关选择虚假跳转或快闪秒切秒回
            val quickReturn = BaseModel.externalCallbackQuickReturn.value
            val useFakeJump = JumpTaskPolicy.shouldUseFakeJump(protocol, jumpMode, quickReturn, title, desc)
            val isQuickFlash = !useFakeJump && JumpTaskPolicy.shouldUseQuickFlashRealJump(protocol, quickReturn, title, desc)
            val stayMs = JumpTaskPolicy.stayDurationMs(protocol, useFakeJump, quickReturn, title, desc)
            if (isThirdParty) {
                val jumped = com.mangi.taotaosign.util.ActivityJumpHelper.jumpToExternalApp(
                    resolvedAction = resolvedAction,
                    landingUrl = resolvedLandingUrl,
                    stayDurationMs = stayMs,
                    fakeJump = useFakeJump,
                    board = "farm",
                    taskTitle = title,
                    quickFlash = isQuickFlash
                ) { logFarm(it) }

                if (!jumped) {
                    if (!useFakeJump && protocol == JumpProtocol.EXTERNAL_CALLBACK_SWITCH) {
                        Status.setFlagToday(rkey)
                        logFarm("ℹ️ 农场跳转任务[$title] 未安装目标App且无可用落地页，今日跳过")
                        return
                    }
                    logFarm("⏳ 农场跳转任务[$title] 页面停留模拟中 (${DurationFormatter.format(stayMs)})...")
                    delay(stayMs)
                }

                // 跳转并切回后，检查服务端是否已由外部回调达成完成
                val checkAttempts = if (jumped && !useFakeJump) 2 else 1
                for (attempt in 0 until checkAttempts) {
                    if (attempt > 0) delay(1500L)
                    val checkItem = queryFarmTaskStatus(sceneId, did)
                    val checkComplete = checkItem?.optBoolean("complete", false) == true ||
                            checkItem?.optJSONObject("progress")?.optString("status") == "CURRENT_COMPLETE" ||
                            checkItem?.optJSONObject("progress")?.optBoolean("reachLimit", false) == true
                    if (checkComplete) {
                        Status.setFlagToday("farm::done::$sceneId::$did")
                        logFarm("✅ 农场跳转任务[$title] 外部跳转已由服务端确认完成，$ACTUAL_CREDIT_NOTICE")
                        return
                    }
                    if (jumped && !useFakeJump && checkItem == null) {
                        val sceneReq = JSONObject().apply {
                            put("sceneId", sceneId)
                            put("from", "page")
                            val curAsac = AsacManager.latestAsac
                            if (curAsac.isNotEmpty()) put("asac", curAsac)
                        }
                        val sceneResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", sceneReq.toString(), version = "1.0", needEcode = true)
                        if (CoinProgressReview.classifyWithListRemoval(sceneResp, did, 0, 1) == CoinProgressReview.Result.COMPLETE) {
                            Status.setFlagToday("farm::done::$sceneId::$did")
                            logFarm("✅ 农场跳转任务[$title] 外部跳转已由服务端确认完成（已移出待办列表），$ACTUAL_CREDIT_NOTICE")
                            return
                        }
                    }
                }
            } else {
                if (useFakeJump && FakeJumpCoordinator.isDispatchableExternalScheme(resolvedAction)) {
                    ActivityJumpHelper.simulateFakeJump(
                        resolvedAction = resolvedAction,
                        landingUrl = resolvedLandingUrl,
                        stayDurationMs = stayMs,
                        board = "farm",
                        taskTitle = title
                    ) { logFarm(it) }
                } else {
                    logFarm("🎭 农场端内跳转任务[$title] 伪装停留 ${DurationFormatter.format(stayMs)}（前台不切出）...")
                    delay(stayMs)
                    ActivityJumpHelper.recordProtocolAudit(
                        board = "farm",
                        taskTitle = title,
                        target = FakeJumpCoordinator.describeTarget(resolvedAction, resolvedLandingUrl),
                        stayMs = stayMs,
                        outcome = "PASS"
                    )
                }
            }

            // 4. trigger (官方链路第四步：结算发奖，携带完整规范字段)
            val trigReq = JSONObject().apply {
                put("activityId", activityId)
                put("hd_from_id", activityId)
                put("deliveryId", did)
                put("implId", curImplId)
                put("fromToken", curFromToken)
                put("sceneId", sceneId)
                put("from", "page")
                val currentAsac = currentParams.optString("asac").ifEmpty { AsacManager.latestAsac }
                if (currentAsac.isNotEmpty()) put("asac", currentAsac)
                put("awardIndex", currentParams.optString("awardIndex", "1"))
                put("samplingRate", currentParams.optString("samplingRate", "10"))
                put("bizCode", "farm")
                put("subBizCode", "orchard")
                if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
                put("isReportExposure", "true")
            }
            val trigResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.trigger", trigReq.toString(), version = "1.0", needEcode = true)

            val trigJson = try { JSONObject(trigResp) } catch (_: Throwable) { null }
            val dataObj = trigJson?.optJSONObject("data")
            val errorCode = dataObj?.optString("errorCode", "") ?: ""
            val errorMsg = dataObj?.optString("errorMsg", "") ?: ""

            val isSuccess = (errorCode.equals("success", ignoreCase = true) || trigResp.contains("\"errorCode\":\"success\"")) &&
                    !errorCode.contains("idempotent") && !trigResp.contains("IDEMPOTENT_SELECT_ERROR")

            if (isSuccess) {
                Status.setFlagToday("farm::done::$sceneId::$did")
                AsacManager.reportCredentialSuccess()
                val settled = RewardReceiptExtractor.extractSettledFromResponse(trigResp, did, "肥料")
                settled?.numericAmount?.let { sessionConfirmedFertilizer += it }
                logFarm("✅ 农场跳转任务[$title] 结算成功，${RewardReceiptExtractor.formatSettlementTail(settled)}")
            } else if (errorCode.contains("idempotent") || trigResp.contains("IDEMPOTENT_SELECT_ERROR")) {
                Status.setFlagToday("farm::done::$sceneId::$did")
                logFarm("ℹ️ 农场跳转任务[$title] 今日已完成过(幂等确认)")
            } else if (trigResp.contains("REQUEST_SOURCE_REJECT") || trigResp.contains("FROM_FILTER_NOT_HIT") || errorCode == "request_auth_failed" || errorCode == "client_request_forbidden") {
                if (protocol == JumpProtocol.EXTERNAL_CALLBACK_SWITCH) {
                    Status.setFlagToday("farm::ext_callback::$sceneId::$did")
                    logFarm("ℹ️ 农场外部跳转[$title] 需对方App端外回调（当前虚假跳转不切出），本次跳过")
                } else {
                    Status.setFlagToday(rkey)
                    if (AsacManager.isCredentialFailure(trigResp)) {
                        AsacManager.reportCredentialFailure(
                            ApplicationHook.appContext, "farm::jump::$sceneId::$did", "$title ($errorCode)"
                        )
                    }
                    logFarm("ℹ️ 农场跳转任务[$title] 服务端来源限制，今日跳过")
                }
            } else if (errorCode.contains("reach_upper_limit") || trigResp.contains("REACH_UPPER_LIMIT")) {
                Status.setFlagToday("farm::done::$sceneId::$did")
                logFarm("🎯 农场跳转任务[$title] 已达今日上限，按完成处理")
            } else {
                logFarmFailure("农场跳转任务[$title] 反馈: $errorCode ($errorMsg)")
            }
            delay(1200L)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            logFarmError("农场跳转任务[$title] 执行异常: ${e.message}")
        }
    }



    /**

     * 肥料礼包与定时签到领取

     */

    private suspend fun executeFarmSignTask(

        sceneId: String,

        did: String,

        title: String,

        params: JSONObject

    ) {

        val skey = "farm::sign::$sceneId::$did"

        if (Status.hasFlagToday(skey)) return



        logFarm("🎁 农场领取礼包/签到[$title]")

        val implId = params.optString("implId", "")

        val fromToken = params.optString("fromToken", "")

        val activityId = params.optString("activityId", "100085")



        try {
            if (RequestManager.isCircuitOpen()) return

            val account = UserMap.currentUid.orEmpty()
            val journal = ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
            if (account.isBlank() || journal == null || !journal.tryBegin(account, "farm-sign", sceneId, did)) {
                logFarmFailure("农场礼包[$title] 存在待核实记录或存储不可用，未发送点击和结算")
                return
            }

            val clickReq = JSONObject().apply {
                put("sceneId", sceneId)
                put("deliveryId", did)
                put("implId", implId)
                put("fromToken", fromToken)
            }

            RequestManager.requestString("mtop.taobao.pentaprism.scene.reportClick", clickReq.toString(), version = "1.0")
            if (RequestManager.isCircuitOpen()) {
                journal.resolveForActiveRun(account, "farm-sign", sceneId, did)
                logFarm("⏸️ 检测到断网暂停信号，未发送农场礼包[$title]结算请求")
                return
            }

            val trigReq = JSONObject().apply {
                put("activityId", activityId)
                put("deliveryId", did)
                put("implId", implId)
                put("fromToken", fromToken)
                put("sceneId", sceneId)
                put("awardIndex", params.optString("awardIndex", "1"))
                put("samplingRate", "0")
                put("bizCode", "farm")
                put("subBizCode", "orchard")
            }

            val trigResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.trigger", trigReq.toString(), version = "1.0")
            if (trigResp.isBlank() && (RequestManager.wasLastRequestUnsentNetworkError() || RequestManager.isCircuitOpen())) {
                journal.resolveForActiveRun(account, "farm-sign", sceneId, did)
                logFarmFailure("农场礼包[$title] 网络不可用(${RequestManager.lastResponseRetCode()})，请求未发出")
                return
            }

            val trigJson = try { JSONObject(trigResp) } catch (_: Throwable) { null }
            val dataObj = trigJson?.optJSONObject("data")
            val errorCode = dataObj?.optString("errorCode", "") ?: ""

            val isSuccess = (errorCode.equals("success", ignoreCase = true) || trigResp.contains("\"errorCode\":\"success\"")) &&
                    !errorCode.contains("idempotent") && !trigResp.contains("IDEMPOTENT_SELECT_ERROR")

            if (isSuccess) {
                Status.setFlagToday(skey)
                journal.resolveForActiveRun(account, "farm-sign", sceneId, did)
                val settled = RewardReceiptExtractor.extractSettledFromResponse(trigResp, did, "肥料")
                settled?.numericAmount?.let { sessionConfirmedFertilizer += it }
                logFarm("✅ 农场礼包[$title] 领取请求成功，${RewardReceiptExtractor.formatSettlementTail(settled)}")
            } else if (errorCode.contains("idempotent") || errorCode.contains("repeat") || trigResp.contains("IDEMPOTENT_SELECT_ERROR")) {
                Status.setFlagToday(skey)
                journal.resolveForActiveRun(account, "farm-sign", sceneId, did)
                logFarm("ℹ️ 农场礼包[$title] 今日已领取过(幂等确认)")
            } else {
                val errorMsg = dataObj?.optString("errorMsg", "") ?: ""
                logFarmFailure("农场礼包[$title] 反馈: $errorCode ($errorMsg)")
            }

            delay(1200L)

        } catch (e: Throwable) {

            if (e is kotlinx.coroutines.CancellationException) throw e
            logFarmError("农场礼包[$title] 执行异常: ${e.message}")

        }

    }

    /**
     * 领取农场 Pentaprism 场景奖励 (针对非自动发奖但已达标完成的任务)
     */
    private suspend fun claimFarmAward(sceneId: String, did: String, title: String, params: JSONObject) {
        val key = "farm::award::$sceneId::$did"
        if (Status.hasFlagToday(key)) return
        try {
            val req = JSONObject().apply {
                put("activityId", params.optString("activityId", "100085"))
                put("deliveryId", did)
                put("implId", params.optString("implId", ""))
                put("sceneId", sceneId)
                put("awardIndex", params.optString("awardIndex", "1"))
                put("asac", AsacManager.latestAsac)
                put("bizCode", "farm")
                put("subBizCode", "orchard")
            }
            if (RequestManager.isCircuitOpen()) return
            val account = UserMap.currentUid.orEmpty()
            val journal = ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
            if (account.isBlank() || journal == null) {
                logFarmFailure("农场领奖无法创建待核实记录，未发送请求")
                return
            }
            val awardKey = "$did:${req.optString("awardIndex")}"
            val res = journal.submitOnce(account, "farm-award", sceneId, awardKey) {
                RequestManager.requestString("mtop.taobao.pentaprism.scene.award", req.toString(), version = "1.0", needEcode = true)
            } ?: run {
                logFarmFailure("农场领奖[$title] 存在待核实记录或存储不可用，未重复发送")
                return
            }
            if (res.isBlank() && RequestManager.wasLastRequestUnsentNetworkError()) {
                journal.resolveForActiveRun(account, "farm-award", sceneId, awardKey)
                logFarmFailure("农场任务[$title] 领奖网络不可用(${RequestManager.lastResponseRetCode()})，请求未发出")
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
                    journal.resolveForActiveRun(account, "farm-award", sceneId, awardKey)
                    logFarm("ℹ️ 农场任务[$title] 奖励今日已全部领取过(无需重复领取)")
                }
                aEc.equals("success", true) -> {
                    Status.setFlagToday(key)
                    journal.resolveForActiveRun(account, "farm-award", sceneId, awardKey)
                    val settled = RewardReceiptExtractor.extractSettledFromResponse(res, did, "肥料")
                    settled?.numericAmount?.let { sessionConfirmedFertilizer += it }
                    logFarm("✅ 农场任务[$title] 领奖请求成功，${RewardReceiptExtractor.formatSettlementTail(settled)}")
                }
                res.contains("only_auto_award_allowed") -> {
                    Status.setFlagToday(key)
                    logFarm("ℹ️ 农场任务[$title] 为自动发放类，跳过手动领取")
                }
                res.contains("task_not_complete") -> {
                    Status.setFlagToday(key)
                    logFarmFailure("⚠️ 农场任务[$title] 任务未完成，领奖被拒，当日不再重试")
                }
                res.contains("param_invalid") -> {
                    logFarmFailure("❌ 农场任务[$title] 领奖参数错误: ${res.take(120)}")
                }
                else -> {
                    logFarmFailure("农场任务[$title] 领奖未成功: ${res.take(120)}")
                }
            }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            logFarmFailure("农场任务[$title] 领奖异常: ${e.message}")
        }
    }
    /**

     * 查询农场可浇水状态 (对齐原版 queryFarm: main.refresh)

     */

    private fun queryOrchardWaterLeft(): Int {

        logFarm("农场：阶段四·只读盘点(浇水)")

        try {

            val req = "{\"sceneCode\":\"FUGUO\"}"

            val resp = RequestManager.requestString("mtop.tmall.farm.orchard.main.refresh", req, version = "1.0")

            if (!resp.contains("SUCCESS")) {

                logFarmFailure("农场状态读取失败: " + (if (resp.length > 80) resp.substring(0, 80) else resp))

                return 0

            }



            val data = JSONObject(resp).optJSONObject("data") ?: run { logFarmFailure("农场状态响应缺少数据"); return 0 }

            val gameInfo = data.optJSONObject("gameInfo") ?: run { logFarmFailure("农场状态响应缺少 gameInfo"); return 0 }

            val acc = gameInfo.optJSONObject("accountInfo") ?: run { logFarmFailure("农场状态响应缺少 accountInfo"); return 0 }

            if (!acc.has("wateringLeftTimes") || acc.isNull("wateringLeftTimes")) {
                logFarmFailure("农场状态响应缺少可浇水次数")
                return 0
            }

            val plant = gameInfo.optJSONObject("plantInfo") ?: JSONObject()

            val seedStage = plant.optJSONObject("seedStage")

            val stageName = seedStage?.optString("stageName", "") ?: ""



            val left = acc.optInt("wateringLeftTimes", 0)

            val cost = acc.optInt("wateringCost", 600)



            logFarm("📋 农场盘点: 可浇水 $left 次, 每次消耗 $cost 肥料" + (if (stageName.isNotEmpty()) ", 当前阶段: [$stageName]" else ""))

            return left

        } catch (e: Throwable) {

            if (e is kotlinx.coroutines.CancellationException) throw e
            logFarmError("农场盘点异常: ${e.message}")

            return 0

        }

    }



    /**

     * 执行浇水 (对齐原版 execFarmWater: watering.ratio + plant.watering needEcode=true)

     */

    private suspend fun execWatering(totalCount: Int) {

        val maxTimes = Math.min(totalCount, 30) // 单轮最多浇 30 次，防止耗时过长

        logFarm("💧 农场：阶段四·执行浇水，计划执行 $maxTimes 次")



        var done = 0

        val asac = AsacManager.latestAsac



        for (i in 1..maxTimes) {

            try {

                // 1. 前置刷新双倍卡

                if (farmDouble.value) {

                    val ratioReq = "{\"sceneCode\":\"FUGUO\",\"asac\":\"$asac\",\"from\":\"sousuo_yts\",\"cardIds\":\"[]\"}"

                    RequestManager.requestString("mtop.tmall.farm.orchard.watering.ratio", ratioReq, version = "1.0")

                }



                // 2. 执行浇水 (needEcode = true)

                val waterReq = "{\"sceneCode\":\"FUGUO\",\"asac\":\"$asac\",\"from\":\"sousuo_yts\",\"bizType\":\"\",\"bizToken\":\"\",\"extraParams\":\"{\\\"hdFrom\\\":\\\"sousuo_yts\\\"}\"}"

                val resp = RequestManager.requestString("mtop.tmall.farm.orchard.plant.watering", waterReq, version = "1.0", needEcode = true)

                if (RequestManager.isCircuitOpen()) break

                when (classifyWateringResponse(resp)) {
                    WateringReceipt.CONFIRMED -> {
                        done++
                        logFarm("💧 农场第 $i 次浇水成功")
                    }
                    WateringReceipt.READY_TO_HARVEST -> {
                        logFarm("🍎 农场果树已成熟待收获或换种，停止继续浇水")
                        break
                    }
                    WateringReceipt.LIMIT_OR_EMPTY -> {
                        logFarm("ℹ️ 农场肥料不足或已达浇水上限，停止继续浇水")
                        break
                    }
                    WateringReceipt.UNCONFIRMED -> {
                        logFarmFailure("浇水第 $i 次停止: " + (if (resp.length > 80) resp.substring(0, 80) else resp))
                        break
                    }
                }

                delay(2000L)

            } catch (e: Throwable) {

                if (e is kotlinx.coroutines.CancellationException) throw e
                logFarmError("农场浇水异常, 停止: ${e.message}")

                break

            }

        }

        logFarm("农场浇水完成: 本轮共浇水 $done 次")

    }



    /**

     * 执行答题类任务 (支持 AnswerAI 及本地随机选项兜底)

     */

    private suspend fun executeFarmAnswerTask(

        sceneId: String,

        did: String,

        title: String,

        item: JSONObject,

        params: JSONObject

    ) {

        logFarm("📝 芭芭农场——执行答题任务: $title (did=$did)——")

        try {

            val optionsList = mutableListOf<String>()

            val optArr = item.optJSONArray("options") ?: params.optJSONArray("options")

            if (optArr != null && optArr.length() > 0) {

                for (i in 0 until optArr.length()) {

                    optionsList.add(optArr.optString(i))

                }

            } else {

                optionsList.add("A")

                optionsList.add("B")

            }



            val chosenAnswer = com.mangi.taotaosign.task.AnswerAI.AnswerAI.getAnswer(title, optionsList, "farm")

            logFarm("🎯 答题最终选择: [$chosenAnswer]")



            val awardExtra = JSONObject().apply {
                put("answer", chosenAnswer)
            }.toString()

            val asac = AsacManager.latestAsac
            if (asac.isBlank()) {
                logFarmFailure("农场答题[$title]: 当前无可用 asac 凭据，本次跳过以免触发风控")
                return
            }
            val implId = params.optString("implId", "")
            val fromToken = params.optString("fromToken", "")
            val activityId = params.optString("activityId", "100260")

            // 1. reportClick (模拟进入答题)
            val clickReq = JSONObject().apply {
                put("sceneId", sceneId)
                put("deliveryId", did)
                put("implId", implId)
                put("fromToken", fromToken)
                put("from", "page")
            }
            RequestManager.requestString("mtop.taobao.pentaprism.scene.reportClick", clickReq.toString(), version = "1.0")
            delay(1500L)

            // 2. pentaprism trigger (提交答题并结算)
            val triggerReq = JSONObject().apply {
                put("activityId", activityId)
                put("deliveryId", did)
                put("implId", implId)
                put("fromToken", fromToken)
                put("sceneId", sceneId)
                put("from", "page")
                put("asac", asac)
                put("awardExtra", awardExtra)
            }
            val triggerResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.trigger", triggerReq.toString(), version = "1.0")
            val triggerJson = try { JSONObject(triggerResp) } catch (_: Throwable) { null }
            val dataObj = triggerJson?.optJSONObject("data")
            val retCode = triggerJson?.optJSONArray("ret")?.optString(0) ?: ""
            val errCode = dataObj?.optString("errorCode", "") ?: ""

            if (BusinessReceipt.isConfirmed(triggerResp)) {
                Status.setFlagToday("farm::done::$sceneId::$did")
                logFarm("✅ 答题任务[$title] 提交成功，$ACTUAL_CREDIT_NOTICE")
            } else if (errCode.contains("repeat") || errCode.contains("idempotent")) {
                logFarm("ℹ️ 答题任务[$title] 今日已完成过(幂等确认)")
                Status.setFlagToday("farm::done::$sceneId::$did")
            } else {
                logFarmFailure("⚠️ 答题任务提交响应: $retCode $errCode")
            }

        } catch (t: Throwable) {

            if (t is kotlinx.coroutines.CancellationException) throw t
            logFarmError("❌ 答题任务异常: ${t.message}")

        }

    }

    private data class FarmTriggerResult(
        val isSuccess: Boolean,
        val isIdempotent: Boolean,
        val isReject: Boolean,
        val isLimit: Boolean,
        val errorCode: String,
        val errorMsg: String
    )
}
