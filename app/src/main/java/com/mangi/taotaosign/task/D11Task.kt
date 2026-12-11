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
import com.mangi.taotaosign.util.Notify
import com.mangi.taotaosign.util.maps.UserMap
import java.io.File
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 双11限时活动任务模块 (ModelTask)
 * 独立管理双11全场加抵/能量任务，精细区分浏览类与跳转类
 */
class D11Task(private val singleTitle: String? = null, private val bound: D11BoundTask? = null) : ModelTask() {
    private val singleItem get() = singleTitle != null

    private fun boundSessionValid(): Boolean {
        if (!singleItem) return true
        val selection = bound ?: return false
        val loader = ApplicationHook.classLoader ?: return false
        return selection.title == singleTitle && UserMap.currentUid == selection.account &&
            UserMap.accountGeneration == selection.generation && TaskRunState.isRunning() &&
            TaskRunState.allowsAccount(selection.account) &&
            com.mangi.taotaosign.hook.AccountProbe.consistentUser(loader) == selection.account
    }

    companion object {
        private const val TAG = "D11Task"
        private const val ACTUAL_CREDIT_NOTICE = "实际入账请以淘宝活动明细为准"

        /** 网关入口场景，仅用于探活与场景发现，不作为具体任务场景写死 */
        const val ENTRY_SCENE_ID = "8917"

        val d11Query = BooleanModelField("d11_query", "自动盘点双11活动", true, "开启后可仅盘点；开启执行时会自动盘点。手动查询进度独立可用。")
        val d11Do = BooleanModelField("d11_do", "执行双11任务", false, "开启后会先查询，再执行活动任务；关闭后不会执行或领取奖励。")
        val d11TaskBrowse = BooleanModelField("d11_task_browse", "商品与店铺浏览类", true)
        val d11TaskJump = BooleanModelField("d11_task_jump", "端内跳转其他应用类(逛庄园/农场等)", true)
        val d11TaskExternal = BooleanModelField("d11_task_external", "外部App跳转类(防风控默认关)", false, "默认关闭并跳过强回调外部App，消除 REQUEST_SOURCE_REJECT 拒收风险；可在调度策略中切换。")
        val d11Award = BooleanModelField("d11_award", "双11奖励自动领取", true)
        val d11TaskShare = BooleanModelField("d11_task_share", "分享助力类(做不了默认关)", false)
        val d11TaskGame = BooleanModelField("d11_task_game", "游戏互动类(做不了默认关)", false)
        val probeScene = BooleanModelField("probe_scene", "双11手动多场景探测", false)

        const val NO_OPERATIONS = "双11自动盘点和执行均已关闭，已跳过"
        fun hasEnabledOperation() = d11Query.value || d11Do.value

        private fun logD11(msg: String) = Log.d11(TAG, msg)
        private fun logD11Warn(msg: String) = Log.d11(TAG, "⚠️ $msg")
    }

    internal class NoActivity : RunSkipped("双11场景返回空任务列表，本轮无活动")

    private var failures = TaskFailureSummary()
    private fun logD11Error(msg: String, reason: String? = null) {
        if (reason == null) failures.record() else failures.record(reason)
        Log.d11Error(TAG, msg)
    }

    override fun isEnabledByDefault(): Boolean = false

    override fun getName(): String = "双11限时活动"
    override fun getGroup(): ModelGroup = ModelGroup.D11
    override fun getIcon(): String = "svg/group/orchard.svg"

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

    override fun getFields(): ModelFields {
        val f = ModelFields()
        f.addField(d11Query)
        f.addField(d11Do)
        f.addField(d11TaskBrowse)
        f.addField(d11TaskJump)
        f.addField(d11TaskExternal)
        f.addField(d11TaskShare)
        f.addField(d11TaskGame)
        f.addField(d11Award)
        f.addField(probeScene)
        return f
    }

    override fun enabledForRun(): Boolean {
        val reason = when {
            !D11Season.isOpen() -> D11Season.OUTSIDE_WINDOW
            com.mangi.taotaosign.model.Model.getModel(D11Task::class.java)?.isEnable != true -> "双11总开关已关闭，已跳过"
            !hasEnabledOperation() -> NO_OPERATIONS
            singleItem && !d11Do.value -> "双11仅盘点，已跳过单项执行"
            else -> return true
        }
        throw RunSkipped(reason)
    }

    override suspend fun runSuspend() {
        failures = TaskFailureSummary()
        logD11("🔥 双11活动任务流程启动")

        if (!boundSessionValid()) {
            logD11Error("单项任务账号状态已变化或不可验证，请重新查询")
            failures.throwIfFailed()
            return
        }

        // 铁律 1：严禁写死场景 id。
        // 优先从入口 scene 的响应里动态发现真实的下挂场景；探活失败时结束本轮。
        val scenes = if (!singleItem && probeScene.value) {
            discoverScenes()
        } else {
            listOf("8917")
        }

        if (scenes.isEmpty()) {
            throw NoActivity()
        }
        logD11("🎯 本轮待处理场景: ${scenes.joinToString(", ")}")

        var emptyScenes = 0
        var protectedScenes = 0
        for (sceneId in scenes) {
            if (RequestManager.isCircuitOpen()) break
            // 遵循金手指铁律：单场景受拒只影响自身，绝不因此中断其他场景
            val rkeyScene = "d11::scene_reject::$sceneId"
            val rejected = Status.readFlagToday(rkeyScene)
            if (rejected != false) {
                val reason = if (rejected == true) "已有当日拒绝标记" else "无法读取当日状态"
                logD11("场景[$sceneId] $reason，已跳过")
                protectedScenes++
                continue
            }
            try {
                processScene(sceneId)
            } catch (_: NoActivity) {
                emptyScenes++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logD11Error("场景[$sceneId] 处理异常: ${e.message}")
            }
        }

        currentCoroutineContext().ensureActive()
        failures.throwIfFailed()
        if (emptyScenes == scenes.size) throw NoActivity()
        if (emptyScenes + protectedScenes == scenes.size) {
            throw RunSkipped("双11本轮无可处理场景：空列表 $emptyScenes，状态保护 $protectedScenes")
        }
        logD11("✅ 双11活动任务流程结束，实际奖励以淘宝活动明细为准")
    }

    /**
     * 动态发现双11相关场景 id（铁律 1）。
     * 通过入口场景网关响应的 sceneId / action 中的 sceneId 参数采集，入口有有效列表时保留入口。
     */
    private fun discoverScenes(): List<String> {
        val found = LinkedHashSet<String>()

        val probeReq = JSONObject().apply {
            put("sceneId", ENTRY_SCENE_ID)
            put("from", "page")
        }
        val probeResp = RequestManager.requestString(
            "mtop.taobao.pentaprism.scene.query",
            probeReq.toString(),
            version = "1.0",
            needEcode = true
        )
        val model = D11Response.confirmedModel(probeResp) ?: error("双11入口查询失败或缺少任务列表")
        if (model.length() > 0) {
            found.add(ENTRY_SCENE_ID)
            for (i in 0 until model.length()) {
                val item = try { model.getJSONObject(i) } catch (_: Throwable) { continue }
                val assets = item.optJSONObject("assets")
                val params = item.optJSONObject("taskParams")

                // 1) 直接挂在 taskParams / assets.extra 上的 sceneId
                params?.optString("sceneId", "")?.takeIf { it.isNotBlank() }?.let { found.add(it) }
                assets?.optJSONObject("extra")?.optString("sceneId", "")
                    ?.takeIf { it.isNotBlank() }?.let { found.add(it) }

                // 2) 从 action URL 的查询串里抠 sceneId=xxxx
                val action = assets?.optString("action", "") ?: ""
                if (action.isNotBlank()) {
                    Regex("""[?&#]sceneId=(\d+)""").findAll(action).forEach { m ->
                        m.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { found.add(it) }
                    }

                }
            }
        }


        if (found.isNotEmpty()) logD11("🔎 动态发现场景: ${found.joinToString(", ")}")

        return found.toList()
    }

    private suspend fun processScene(sceneId: String) {
        val req = JSONObject().apply {
            put("sceneId", sceneId)
            put("bizCode", "taoCoin")
            put("subBizCode", "town")
            put("from", "page")
        }
        val resp = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", req.toString(), version = "1.0", needEcode = true)
        var model = D11Response.confirmedModel(resp)
        if (model == null) {
            val reqSimple = JSONObject().apply {
                put("sceneId", sceneId)
                put("from", "page")
            }
            model = D11Response.confirmedModel(RequestManager.requestString("mtop.taobao.pentaprism.scene.query", reqSimple.toString(), version = "1.0", needEcode = true))
        }
        if (model == null) {
            logD11Error("场景[$sceneId] 查询失败或响应缺少任务列表，无法判断活动状态")
            return
        }

        if (!singleItem && model.length() == 0) throw NoActivity()

        val selectedIndex = if (singleItem) {
            val titles = (0 until model.length()).map { model.optJSONObject(it)?.optJSONObject("assets")?.optString("title", "")?.trim().orEmpty() }
            val ids = (0 until model.length()).map { model.optJSONObject(it)?.optJSONObject("taskParams")?.optString("deliveryId", "").orEmpty() }
            if (!boundSessionValid()) {
                logD11Error("单项任务查询期间账号变化，已停止")
                return
            }
            val matched = if (bound?.fingerprint != null) {
                D11SingleSelection.findBoundVerified(titles, ids, bound.id)
            } else {
                D11SingleSelection.findBound(titles, ids, singleTitle.orEmpty(), bound?.id.orEmpty())
            }
            matched ?: run {
                val idCount = ids.count { it == bound?.id && it.isNotBlank() }
                val reason = when { idCount == 0 -> "id_missing"; idCount > 1 -> "id_duplicate"; else -> "title_missing_or_changed" }
                logD11Warn("单项快照诊断：匹配失败=$reason，未执行任务")
                logD11Error("单项目调试：所选任务标识已变化、不存在或重复，请重新查询", D11SingleSelection.SNAPSHOT_STALE)
                return
            }
        } else null

        if (selectedIndex != null && bound?.fingerprint != null &&
            D11TaskIdentity.fingerprintVerified(model.optJSONObject(selectedIndex)?.toString().orEmpty()) != bound.fingerprint) {
            val current = model.optJSONObject(selectedIndex)
            val titleChanged = current?.optJSONObject("assets")?.optString("title", "")?.trim() != bound.title
            val changes = D11SnapshotFieldDiff.explain(bound.fingerprint, current?.toString().orEmpty())
            logD11Warn("单项快照诊断：title_changed=$titleChanged，变化字段=$changes；仅记录字段名，不记录值")
            logD11Error("单项目调试：任务内容已变化，请刷新列表并重新确认", D11SingleSelection.SNAPSHOT_STALE)
            return
        }

        logD11("📋 双11场景[$sceneId] 发现 ${model.length()} 个活动项")

        if (!d11Do.value) return

        val pendingAccount = UserMap.currentUid.orEmpty()
        val pendingJournal = try {
            ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
        } catch (_: Throwable) { null }
        if (pendingAccount.isBlank() || pendingJournal == null) {
            logD11Error("账号或待核实记录不可用，停止双11写入任务")
            return
        }

        var consecutiveRejectCount = 0

        for (i in 0 until model.length()) {
            if (selectedIndex != null && i != selectedIndex) continue
            if (RequestManager.isCircuitOpen()) break
            if (consecutiveRejectCount >= 2) {
                logD11Warn("⚠️ 双11场景[$sceneId] 连续多次被服务端拒绝，触发安全熔断保护，终止本场景后续任务")
                break
            }

            val item = model.getJSONObject(i)
            val params = item.optJSONObject("taskParams") ?: continue
            val did = params.optString("deliveryId", "")
            if (did.isEmpty()) continue

            // 累计任务奖励 (如 90900 linked 等里程碑领奖项) 属于阶段达标领取项，不属于浏览/跳转执行任务
            val taskType = params.optString("taskType", item.optString("taskType", ""))
            val assetsMode = item.optString("assetsMode", "")
            if (taskType == "system_task_process_new" || assetsMode == "LINKED" || did == "90900") {
                continue
            }

            // 动态标题规范化提取 (优先使用真实活动标题)
            var title = item.optJSONObject("assets")?.optString("title", "")?.trim() ?: ""
            if (title.isBlank() || title.contains("???") || title == did) {
                val tmplTitle = item.optJSONObject("assets")?.optJSONObject("extra")?.optJSONObject("tmplData")?.optString("title", "")?.trim() ?: ""
                val desc = item.optJSONObject("assets")?.optString("desc", "")?.trim() ?: ""
                val themeTitle = item.optJSONObject("theme")?.optJSONObject("center")?.optString("processTitle", "")?.trim() ?: ""
                title = when {
                    tmplTitle.isNotBlank() && !tmplTitle.contains("???") -> tmplTitle
                    desc.isNotBlank() && !desc.contains("???") && desc.length in 2..20 -> desc
                    themeTitle.isNotBlank() && !themeTitle.contains("???") -> themeTitle
                    else -> {
                        val actionStr = item.optJSONObject("assets")?.optString("action", "") ?: ""
                        when {
                            actionStr.contains("items_search") -> "搜索好物"
                            actionStr.contains("fenix_kgb") -> "好物浏览"
                            actionStr.startsWith("alipays://") -> "支付宝任务"
                            actionStr.startsWith("ksnebula://") -> "快手任务"
                            else -> "双11任务[$did]"
                        }
                    }
                }
            }

            // 检查多轮进度
            val prog = item.optJSONObject("progress")
            val maxTimes = prog?.optInt("maxTimes", 1) ?: 1
            var curTimes = prog?.optInt("times", 0) ?: 0
            val isComplete = item.optBoolean("complete", false) || prog?.optString("status") == "COMPLETE" || curTimes >= maxTimes

            if (pendingJournal.isPending(pendingAccount, "d11", sceneId, did)) {
                val confirmedComplete = D11CompletionStatus.fromProgress(
                    if (prog?.has("times") == true && !prog.isNull("times")) prog.optInt("times", -1) else null,
                    if (prog?.has("maxTimes") == true && !prog.isNull("maxTimes")) prog.optInt("maxTimes", -1) else null,
                    item.optBoolean("complete", false) || prog?.optBoolean("reachLimit", false) == true || prog?.optString("status") == "COMPLETE"
                ) == D11CompletionStatus.COMPLETE
                if (!confirmedComplete) {
                    failures.record()
                    logD11Warn("活动项[$title] 上次结算待核实，停止重复提交")
                    continue
                }
                if (pendingJournal.resolveForActiveRun(pendingAccount, "d11", sceneId, did)) {
                    logD11("活动项[$title] 服务端确认已完成，已解除待核实状态")
                } else {
                    logD11("活动项[$title] 服务端确认已完成（标记暂未解除，按完成处理）")
                }
            }

            // 检查今日是否已完成或已拒绝
            if (isComplete || Status.hasFlagToday("d11::done::$sceneId::$did")) {
                logD11("活动项[$title] 今日已满额完成 ($curTimes/$maxTimes)")
                continue
            }
            val rkey = "d11::reject::$sceneId::$did"
            if (Status.hasFlagToday(rkey)) {
                continue
            }

            val action = item.optJSONObject("assets")?.optString("action", "") ?: ""
            val actionType = item.optJSONObject("assets")?.optString("actionType", "") ?: ""

            val desc = item.optJSONObject("assets")?.optString("desc", "") ?: ""
            val assetsType = item.optJSONObject("assets")?.optString("type", "") ?: ""
            val androidAppName = item.optJSONObject("assets")?.optJSONObject("extra")?.optString("androidAppName", "") ?: ""
            val d11Decision = TaskAdmissionPolicy.evaluate(
                TaskAdmissionPolicy.Descriptor(
                    id = did,
                    title = title,
                    desc = desc,
                    taskType = taskType,
                    actionType = actionType,
                    action = action,
                    assetsMode = assetsMode,
                    androidAppName = androidAppName
                ),
                TaskAdmissionPolicy.Switches(
                    allowBrowseSystem = d11TaskBrowse.value,
                    allowBrowseItem = d11TaskBrowse.value,
                    allowJump = d11TaskJump.value,
                    allowShare = d11TaskShare.value,
                    allowExternalApp = d11TaskExternal.value,
                    allowGame = d11TaskGame.value,
                    allowSign = false
                )
            )
            when (d11Decision.verdict) {
                TaskAdmissionPolicy.Verdict.SKIP_FILTERED -> {
                    logD11("双11活动项[$title] 跳过：${d11Decision.reason}")
                    continue
                }
                TaskAdmissionPolicy.Verdict.SKIP_UNKNOWN -> {
                    logD11("❓ 未知双11任务[$title] 已保守跳过 | did=$did | taskType=$taskType | actionType=$actionType | assetsMode=$assetsMode")
                    continue
                }
                TaskAdmissionPolicy.Verdict.ALLOW -> Unit
            }

            val jumpMode = JumpExecutionMode.fromCode(BaseModel.jumpExecutionMode.value)
            val protocol = JumpTaskPolicy.classify(
                taskType = taskType,
                actionType = actionType,
                action = action,
                title = title,
                androidAppName = androidAppName,
                assetsType = assetsType
            )
            if (JumpTaskPolicy.shouldSkip(protocol, jumpMode)) {
                logD11("ℹ️ 双11活动项[$title] 需第三方App端外回调，已按「${jumpMode.label}」策略跳过")
                continue
            }

            val isThirdPartyApp = d11Decision.reason == "外部App跳转类"
            val isInternalJump = d11Decision.reason == "端内跳转类"
            val isExternalJump = isThirdPartyApp || isInternalJump

            val activityId = params.optString("activityId", "100260")
            val asac = params.optString("asac").ifEmpty { AsacManager.latestAsac }
            var currentParams = JSONObject(params.toString())
            var serverConfirmedComplete = false

            val loopCount = (maxTimes - curTimes).coerceAtLeast(1)
            logD11("🔄 动态多轮活动项[$title] (当前进度: $curTimes/$maxTimes，计划推进 $loopCount 轮)")

            for (round in 1..loopCount) {
                if (!boundSessionValid()) {
                    logD11Error("单项任务账号状态变化，停止后续请求")
                    return
                }
                if (RequestManager.isCircuitOpen()) break
                val beforeRoundProgress = curTimes
                var confirmedAdvance = false
                Notify.updateTaskProgress("双11活动", "[$title] ($curTimes/$maxTimes)")

                // 动态刷新轮次参数 (cloudsail 与动态类任务后续轮次获取最新 implId)
                var currentImplId = currentParams.optString("implId", "")
                var currentFromToken = currentParams.optString("fromToken", "")
                val previousImplId = currentImplId
                val previousFromToken = currentFromToken
                if (round > 1) {
                    val refreshed = try {
                        val refResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", JSONObject().apply {
                            put("sceneId", sceneId)
                            put("from", "page")
                        }.toString(), version = "1.0", needEcode = true)
                        D11RefreshGuard.selectParams(refResp, did)?.let { JSONObject(it) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) { null }
                    if (refreshed == null) {
                        logD11Error("活动项[$title] 第 $round 轮凭证刷新失败或数据不完整，停止本场景后续请求")
                        return
                    }
                    currentParams = mergeTaskParams(currentParams, refreshed)
                    currentImplId = refreshed.optString("implId")
                    currentFromToken = refreshed.optString("fromToken")
                }
                logD11("活动项[$title] 第 $round 轮凭证状态：${D11Diagnostics.credentials(previousImplId, previousFromToken, currentImplId, currentFromToken)}")

                try {
                    // 1. reportClick (激活项目)
                    val clickReq = JSONObject().apply {
                        put("sceneId", sceneId)
                        put("deliveryId", did)
                        put("implId", currentImplId)
                        put("fromToken", currentFromToken)
                        put("from", "page")
                    }
                    if (!boundSessionValid()) { logD11Error("单项任务账号状态变化，已停止"); return }
                    RequestManager.requestString("mtop.taobao.pentaprism.scene.reportClick", clickReq.toString(), version = "1.0", needEcode = true)

                    // 2. queryItem (官方协议：打开任务打点，记录起始时间；携带真实 originQueryId 与 isReportExposure)
                    val originQueryId = Regex("""originQueryId=([a-zA-Z0-9]+)""").find(action)?.groupValues?.get(1)
                        ?: params.optString("originQueryId", "").ifEmpty { item.optString("originQueryId", "") }

                    val queryItemReq = JSONObject().apply {
                        put("deliveryId", did)
                        put("hd_from_id", activityId)
                        put("implId", currentImplId)
                        put("fromToken", currentFromToken)
                        put("sceneId", sceneId)
                        put("from", "page")
                        if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
                        put("isReportExposure", "true")
                    }
                    val qResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.queryItem", queryItemReq.toString(), version = "1.0", needEcode = true)
                    logD11("活动项[$title] 第 $round 轮 queryItem 响应状态：${D11Diagnostics.response(qResp)}")
                    if (D11Diagnostics.shouldStopOnMissingResponse(qResp)) {
                        failures.record()
                        logD11Warn("场景[$sceneId] 查询无响应，停止本场景后续任务，未提交结算")
                        return
                    }

                    val qItemData = try {
                        JSONObject(qResp).optJSONObject("data")
                    } catch (_: Throwable) {
                        null
                    }
                    val qItemParams = queryItemModel(qItemData, did)?.optJSONObject("taskParams")
                    if (qItemParams != null) {
                        currentParams = mergeTaskParams(currentParams, qItemParams)
                        currentImplId = qItemParams.optString("implId", currentImplId)
                        currentFromToken = qItemParams.optString("fromToken", currentFromToken)
                    }

                    if (qResp.contains("REQUEST_SOURCE_REJECT") || qResp.contains("request_auth_failed")) {
                        Status.setFlagToday(rkey)
                        // 铁律 2：只有真正命中凭据级错误特征时才累计，且需多个不同任务同时失效才重置
                        if (AsacManager.isCredentialFailure(qResp)) {
                            AsacManager.reportCredentialFailure(
                                ApplicationHook.appContext, "d11::$sceneId::$did", "queryItem: $title"
                            )
                        }
                        logD11Warn("⚠️ 活动项[$title] 来源被拒(受宿主安全限制)，跳过后续轮次")
                        break
                    }

                    // 2.5 trigger(开始)：仅沉浸浏览需要开始请求；跳转类直接进入停留后单次结算
                    if (JumpTaskPolicy.requiresStartTrigger(protocol)) {
                        val startTrigReq = JSONObject().apply {
                            put("activityId", activityId)
                            put("hd_from_id", activityId)
                            put("deliveryId", did)
                            put("implId", currentImplId)
                            put("fromToken", currentFromToken)
                            put("sceneId", sceneId)
                            put("from", "page")
                            if (asac.isNotEmpty()) put("asac", asac)
                            put("awardIndex", currentParams.optString("awardIndex", "1"))
                            put("samplingRate", currentParams.optString("samplingRate", "10000"))
                            if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
                        }
                        if (!boundSessionValid()) { logD11Error("单项任务账号状态变化，未发送开始请求"); return }
                        val startTrigResp = RequestManager.requestString(
                            "mtop.taobao.pentaprism.scene.trigger",
                            startTrigReq.toString(),
                            version = "1.0",
                            needEcode = true
                        )
                        logD11("活动项[$title] 第 $round 轮开始请求响应状态：${D11Diagnostics.response(startTrigResp)}")
                        if (D11Diagnostics.shouldStopOnMissingResponse(startTrigResp)) {
                            failures.record()
                            logD11Warn("场景[$sceneId] 开始请求无响应，停止本场景后续任务，未提交结算")
                            return
                        }
                        if (startTrigResp.contains("REQUEST_SOURCE_REJECT", ignoreCase = true)) {
                            Status.setFlagToday(rkey)
                            logD11Warn("⚠️ 活动项[$title] 开始结算被拒(来源限制)，跳过后续轮次")
                            break
                        }
                        if (D11Diagnostics.shouldStopOnStartError(startTrigResp)) {
                            failures.record()
                            logD11Warn("场景[$sceneId] 开始请求返回错误，停止本场景后续任务，未进入浏览或提交结算")
                            return
                        }
                        // 开始结算会返回本轮最新 implId / fromToken，后续必须用它们
                        try {
                            val sModel = JSONObject(startTrigResp).optJSONObject("data")?.optJSONObject("model")
                            val sParams = sModel?.optJSONObject("taskParams")
                            if (sParams != null) {
                                currentParams = mergeTaskParams(currentParams, sParams)
                                sParams.optString("implId", "").takeIf { it.isNotEmpty() }?.let { currentImplId = it }
                                sParams.optString("fromToken", "").takeIf { it.isNotEmpty() }?.let { currentFromToken = it }
                            }
                        } catch (_: Throwable) {}
                    }

                    // 3. 停留与浏览：按跳转执行策略选择虚假跳转（保持前台）或真实拉起；随机化拟人停留
                    val quickReturn = BaseModel.externalCallbackQuickReturn.value
                    val useFakeJump = JumpTaskPolicy.shouldUseFakeJump(protocol, jumpMode, quickReturn, title, desc)
                    val stayMs = JumpTaskPolicy.stayDurationMs(protocol, useFakeJump, quickReturn, title, desc)
                    var externalCompleted = false
                    if (isThirdPartyApp) {
                        val landingUrl = params.optString("landingUrl", "")
                            .ifEmpty { params.optJSONObject("extra")?.optString("landingUrl", "") ?: "" }
                            .ifEmpty { item.optJSONObject("assets")?.optJSONObject("extra")?.optString("landingUrl", "") ?: "" }
                        val jumped = com.mangi.taotaosign.util.ActivityJumpHelper.jumpToExternalApp(
                            resolvedAction = action,
                            landingUrl = landingUrl,
                            stayDurationMs = stayMs,
                            fakeJump = useFakeJump,
                            board = "d11",
                            taskTitle = title,
                            quickFlash = !useFakeJump && JumpTaskPolicy.shouldUseQuickFlashRealJump(protocol, quickReturn, title, desc)
                        ) { logD11(it) }
                        if (!jumped) {
                            logD11("活动项[$title] 第 $round/$loopCount 轮 外部跳转模拟中(${DurationFormatter.format(stayMs)})...")
                            delay(stayMs)
                        } else {
                            // 外部应用跳转并自动切回后，先查验服务端是否已达成完成(如闲鱼/百度由端外直接结算)
                            try {
                                val checkResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.queryItem", queryItemReq.toString(), version = "1.0", needEcode = true)
                                val checkData = JSONObject(checkResp).optJSONObject("data")
                                val checkModel = queryItemModel(checkData, did)
                                val checkProg = checkModel?.optJSONObject("progress")
                                val checkComplete = checkModel?.optBoolean("complete", false) == true ||
                                        checkProg?.optString("status") == "CURRENT_COMPLETE" ||
                                        checkProg?.optBoolean("reachLimit", false) == true
                                if (checkComplete) {
                                    val settledExt = RewardReceiptExtractor.extractSettledFromResponse(checkResp, did, "能量")
                                    logD11("✅ 活动项[$title] 外部跳转已由服务端确认完成，${RewardReceiptExtractor.formatSettlementTail(settledExt)}")
                                    curTimes = maxTimes
                                    serverConfirmedComplete = true
                                    Status.setFlagToday("d11::done::$sceneId::$did")
                                    externalCompleted = true
                                    break
                                }
                            } catch (_: Throwable) {}
                        }
                    } else if (isExternalJump) {
                        if (useFakeJump && FakeJumpCoordinator.isDispatchableExternalScheme(action)) {
                            ActivityJumpHelper.simulateFakeJump(
                                resolvedAction = action,
                                stayDurationMs = stayMs,
                                board = "d11",
                                taskTitle = title
                            ) { logD11(it) }
                        } else {
                            logD11("🎭 活动项[$title] 第 $round/$loopCount 轮 端内跳转伪装停留(${DurationFormatter.format(stayMs)}，前台不切出)...")
                            delay(stayMs)
                            ActivityJumpHelper.recordProtocolAudit(
                                board = "d11",
                                taskTitle = title,
                                target = FakeJumpCoordinator.describeTarget(action, ""),
                                stayMs = stayMs,
                                outcome = "PASS"
                            )
                        }
                    } else {
                        logD11("活动项[$title] 第 $round/$loopCount 轮 执行沉浸式浏览(${DurationFormatter.format(stayMs)})...")
                        delay(stayMs)
                    }

                    if (externalCompleted) break

                    if (!boundSessionValid()) { logD11Error("单项任务账号状态变化，未提交结算"); return }

                    // A3: 获取配置期望收益文案
                    val expectedAward = extractConfiguredD11Reward(item).ifEmpty { "能量" }
                    logD11("活动项[$title] 第 $round/$loopCount 轮准备提交结算 (期望: $expectedAward)...")

                    // B1: 心跳完成后的结算与查验封装为 NonCancellable 原子段，防止半路被取消打断
                    var settlementMissing = false
                    var pendingBlocked = false
                    val (isSucc, isIdempotent, isReject, isLimit, ecRes) = withContext(NonCancellable) {
                        // 4. trigger complete (结算发奖：根据真实抓包规范携带完整字段)
                        val trigCompReq = JSONObject().apply {
                            put("activityId", activityId)
                            put("hd_from_id", activityId)
                            put("deliveryId", did)
                            put("implId", currentImplId)
                            put("fromToken", currentFromToken)
                            put("sceneId", sceneId)
                            put("from", "page")
                            if (asac.isNotEmpty()) put("asac", asac)
                            put("awardIndex", currentParams.optString("awardIndex", "1"))
                            put("samplingRate", currentParams.optString("samplingRate", "10000"))
                            if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
                            put("isReportExposure", "true")
                        }
                        if (!pendingJournal.tryBegin(pendingAccount, "d11", sceneId, did)) {
                            pendingBlocked = true
                            return@withContext TriggerResult(false, false, false, false, "pending")
                        }
                        val compResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.trigger", trigCompReq.toString(), version = "1.0", needEcode = true)
                        if (BusinessReceipt.isConfirmed(compResp)) {
                            val saved = SettlementEvidenceStore.recordForActiveRun(
                                ApplicationHook.appContext?.filesDir, pendingAccount, "d11", sceneId, did,
                                true, false, System.currentTimeMillis()) {
                                ApplicationHook.classLoader?.let { com.mangi.taotaosign.hook.AccountProbe.consistentUser(it) }
                            }
                            if (!saved) logD11("⚠️ 结算证据未保存，到账请在淘宝明细核对")
                        }
                        logD11("活动项[$title] 第 $round 轮结算响应状态：${D11Diagnostics.response(compResp)}")
                        settlementMissing = D11Diagnostics.shouldStopOnMissingResponse(compResp)
                        val dRes = try { JSONObject(compResp).optJSONObject("data") } catch (_: Throwable) { null }
                        val ec = dRes?.optString("errorCode", "") ?: ""

                        val succ = compResp.contains("\"errorCode\":\"success\"") || ec.equals("success", ignoreCase = true)
                        val idemp = ec.contains("idempotent") || ec.contains("repeat") || compResp.contains("IDEMPOTENT_SELECT_ERROR")
                        val rej = compResp.contains("REQUEST_SOURCE_REJECT") || ec == "request_auth_failed" || compResp.contains("task_not_complete")
                        val limit = ec.contains("reach_upper_limit") || compResp.contains("REACH_UPPER_LIMIT")

                        if (succ) {
                            val expectedD11 = RewardReceiptExtractor.extractConfiguredFromTaskJson(item.toString(), "能量")
                            val settledD11 = RewardReceiptExtractor.extractSettledFromResponse(compResp, did, "能量")
                            logD11("活动项[$title] 第 $round 轮结算响应成功，${RewardReceiptExtractor.formatSettlementTail(settledD11, expectedD11)}")

                            run {
                                // 即使预计为最后一轮，也必须读取服务端状态。
                                var checkedStatus = D11CompletionStatus.UNKNOWN
                                try {
                                    val refResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", JSONObject().apply {
                                        put("sceneId", sceneId)
                                        put("from", "page")
                                    }.toString(), version = "1.0", needEcode = true)
                                    val refModel = JSONObject(refResp).optJSONObject("data")?.optJSONArray("model")
                                    if (refModel != null) {
                                        var foundNext = false
                                        for (mIdx in 0 until refModel.length()) {
                                            val mItem = refModel.getJSONObject(mIdx)
                                            val mParams = mItem.optJSONObject("taskParams")
                                            if (mParams?.optString("deliveryId") == did) {
                                                val p = mItem.optJSONObject("progress")
                                                val sTimes = if (p != null && p.has("times") && !p.isNull("times")) p.optInt("times", -1) else null
                                                confirmedAdvance = D11Diagnostics.canContinueAfterSettlement(beforeRoundProgress, sTimes)
                                                val sMax = if (p != null && p.has("maxTimes") && !p.isNull("maxTimes")) p.optInt("maxTimes", -1) else null
                                                checkedStatus = D11CompletionStatus.fromProgress(sTimes, sMax, p?.optBoolean("reachLimit", false) == true || p?.optString("status") == "COMPLETE")
                                                if (sTimes != null && sTimes >= 0) curTimes = sTimes
                                                val newImpl = mParams.optString("implId", "")
                                                val newToken = mParams.optString("fromToken", "")
                                                if (checkedStatus == D11CompletionStatus.COMPLETE) {
                                                    serverConfirmedComplete = true
                                                    Status.setFlagToday("d11::done::$sceneId::$did")
                                                    logD11("🎯 活动项[$title] 服务端已确认完成 (进度: ${sTimes ?: "未知"}/${sMax ?: "未知"})")
                                                    break
                                                }
                                                if (checkedStatus == D11CompletionStatus.INCOMPLETE) logD11("📋 活动项[$title] 服务端进度: $sTimes/$sMax，尚未完成")
                                                if (newImpl.isNotEmpty() && newImpl != currentImplId) {
                                                    currentImplId = newImpl
                                                    currentFromToken = newToken
                                                    foundNext = true
                                                }
                                                break
                                            }
                                        }
                                        if (curTimes < maxTimes && !foundNext) {
                                            logD11("ℹ️ 活动项[$title] 当前进度 $curTimes/$maxTimes；未发现不同的下一轮 implId（不会改变现有执行流程）")
                                        }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {}
                                if (checkedStatus == D11CompletionStatus.UNKNOWN) {
                                    failures.record()
                                    logD11Warn("活动项[$title] 结算后未取得有效服务端进度，完成状态未确认")
                                } else if (checkedStatus == D11CompletionStatus.INCOMPLETE &&
                                    (round == loopCount || curTimes >= maxTimes)) {
                                    failures.record()
                                    logD11Warn("活动项[$title] 本轮结束时服务端仍显示未完成")
                                }
                            }
                        }
                        if ((confirmedAdvance || serverConfirmedComplete) && !pendingJournal.resolveForActiveRun(pendingAccount, "d11", sceneId, did)) {
                            failures.record()
                            logD11Warn("活动项[$title] 已复查但待核实记录无法解除，停止后续轮次")
                            confirmedAdvance = false
                        }
                        TriggerResult(succ, idemp, rej, limit, ec)
                    }

                    if (pendingBlocked) {
                        failures.record()
                        logD11Warn("活动项[$title] 待核实记录无法创建或已有记录，未发送结算")
                        break
                    }
                    if (settlementMissing) {
                        failures.record()
                        logD11Warn("场景[$sceneId] 结算无响应，等待 10 秒后只读复查进度；不重发结算")
                        delay(10_000L)
                        if (!TaskRunState.isRunning() || !TaskRunState.allowsAccount(pendingAccount) || RequestManager.isCircuitOpen()) {
                            logD11Warn("账号状态变化或请求保护开启，取消复查；待核实记录保留")
                            return
                        }
                        val progress = try {
                            val request = JSONObject().put("sceneId", sceneId).put("from", "page")
                            val response = RequestManager.requestString("mtop.taobao.pentaprism.scene.query", request.toString(), version = "1.0", needEcode = true)
                            if (TaskRunState.allowsAccount(pendingAccount)) D11PendingProgress.read(response, did) else null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) { null }
                        if (progress == null) logD11Warn("只读复查未确认该任务进度；待核实记录保留")
                        else logD11("📋 只读复查活动项[$title] 当前进度 $progress；不代表本笔到账，待核实记录保留")
                        logD11Warn("停止本场景后续任务，避免重复提交")
                        return
                    }
                    if (isSucc) {
                        consecutiveRejectCount = 0
                        AsacManager.reportCredentialSuccess()
                        if (serverConfirmedComplete || curTimes >= maxTimes) break
                        if (!confirmedAdvance) {
                            failures.record()
                            logD11Warn("活动项[$title] 服务端进度未确认增加，停止后续轮次，避免重复提交")
                            break
                        }
                    } else if (isIdempotent) {
                        failures.record()
                        logD11Warn("⚠️ 活动项[$title] 第 $round 轮遇到幂等重复拦截(不可重复提交旧凭证)，结束本项后续轮次")
                        break
                    } else if (isReject) {
                        failures.record()
                        // 铁律 2：只记该任务自己的当日拒绝标记，绝不因此清空全局 asac
                        Status.setFlagToday("reject::$did")
                        Status.setFlagToday(rkey)
                        consecutiveRejectCount++
                        val asacReset = AsacManager.reportCredentialFailure(
                            ApplicationHook.appContext, "d11::$sceneId::$did", "$title ($ecRes)"
                        )
                        logD11Warn("⚠️ 活动项[$title] 结算来源被拒(已记入今日黑名单)，跳过后续轮次")
                        if (asacReset) {
                            logD11Warn("⚠️ 多个不同任务均报凭据失效，已重置 asac 等待重新捕获")
                        }
                        if (consecutiveRejectCount >= 2) {
                            logD11Warn("⚠️ 双11连续多次遇到被拒信号，触发安全熔断保护，终止本场景后续任务")
                            break
                        }
                        break
                    } else if (isLimit) {
                        serverConfirmedComplete = true
                        Status.setFlagToday("d11::done::$sceneId::$did")
                        Status.setFlagToday(rkey)
                        logD11("🎯 活动项[$title] 已达今日上限(REACH_UPPER_LIMIT)，按完成处理")
                        break
                    } else {
                        failures.record()
                        logD11Warn("活动项[$title] 第 $round 轮结算未识别为成功，具体分类见结算响应状态；实际到账未确认")
                        break
                    }

                    // B4: 轮次间隔平滑随机化 (轻量跳转 4~8s，普通沉浸 8~18s)
                    if (round < loopCount) TaskDelays.waitBetween(category = false, minimumMs = if (isExternalJump) 4000L else 8000L)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    logD11Error("活动项[$title] 第 $round 轮异常: ${e.message}")
                    break
                }
            }

            if (serverConfirmedComplete) {
                Status.setFlagToday("d11::done::$sceneId::$did")
                logD11("🎉 活动项[$title] 服务端已确认完成，$ACTUAL_CREDIT_NOTICE")
            }
        }

        // 阶段三：扫尾自动领奖
        if (!singleItem && d11Award.value) {
            // 【重要】不能拿执行前的 model 快照去领奖。
            // 任务刚做完时，服务端的 times / subList 状态已经变了，旧快照会把
            // 「已达标的档位」误判为未达标，导致 10/20/50 这类累计档位永远领不到。
            // 这里先重新拉一次最新场景数据，再基于最新进度领奖。
            if (!RequestManager.isCircuitOpen()) {
                val latest = refreshSceneModel(sceneId) ?: run {
                    logD11Warn("场景[$sceneId] 最新进度未确认，本轮跳过领奖")
                    return
                }
                if (!RequestManager.isCircuitOpen()) claimSceneAwards(sceneId, latest)
            }
        }
    }

    /**
     * 重新拉取指定场景的最新 model（用于领奖前刷新进度与档位状态）。
     * 回执未确认时返回 null。
     */
    private fun refreshSceneModel(sceneId: String): JSONArray? {
        return try {
            val req = JSONObject().apply {
                put("sceneId", sceneId)
                val asac = AsacManager.latestAsac
                if (asac.isNotEmpty()) put("asac", asac)
                put("extendParams", "{\"SCENEWIDGET-ISSUPPORT\":\"true\",\"isIconSupport\":\"true\"}")
            }
            val resp = RequestManager.requestString(
                "mtop.taobao.pentaprism.scene.query",
                req.toString(),
                version = "1.0",
                needEcode = true
            )
            D11Response.confirmedModel(resp)?.takeIf { it.length() > 0 }
        } catch (_: Throwable) {
            null
        }
    }

    private data class TriggerResult(
        val isSucc: Boolean,
        val isIdempotent: Boolean,
        val isReject: Boolean,
        val isLimit: Boolean,
        val ecRes: String
    )

    /**
     * 累计任务奖励的单个档位。
     *
     * @param idx          子项下标（用于日志定位）
     * @param awardIdx     服务端 awardIndex（领奖必须原样透传）
     * @param threshold    达标所需的已完成任务数（如 10 / 20 / 50）
     * @param key          当日去重标记
     * @param status       服务端档位状态
     * @param params       档位 taskParams（含 implId / fromToken）
     * @param reachByServer 服务端是否已确认该档达标
     */
    private data class Tier(
        val idx: Int,
        val awardIdx: String,
        val threshold: Int,
        val key: String,
        val status: String,
        val params: JSONObject,
        val reachByServer: Boolean
    )

    /**
     * 自动领取双11场景中已完成任务的待领奖励 (A1 & A2 规范)
     */
    private suspend fun claimSceneAwards(sceneId: String, model: JSONArray) {
        try {
            val account = UserMap.currentUid.orEmpty()
            val journal = ApplicationHook.appContext?.filesDir?.let { PendingSettlementJournal(File(it, "pending-settlements")) }
            if (account.isBlank() || journal == null) {
                logD11Error("双11领奖无法创建待核实记录，未发送请求")
                return
            }
            for (k in 0 until model.length()) {
                if (RequestManager.isCircuitOpen()) break
                val item = model.getJSONObject(k)
                val params = item.optJSONObject("taskParams") ?: continue
                val did = params.optString("deliveryId", "")
                var title = item.optJSONObject("assets")?.optString("title", "")?.trim() ?: ""
                if (title.isBlank() || title == did) {
                    title = item.optJSONObject("theme")?.optJSONObject("center")?.optString("processTitle", "")?.trim() ?: ""
                }
                if (title.isBlank()) title = "任务[$did]"
                val complete = item.optBoolean("complete", false) || item.optString("complete") == "true"
                val itemStatus = item.optString("status", "")
                val progress = item.optJSONObject("progress")
                val times = progress?.optInt("times", 0) ?: 0
                val maxTimes = progress?.optInt("maxTimes", 1) ?: 1
                val isReach = progress?.optBoolean("reachLimit", false) == true || times >= maxTimes

                // 1. 直接完成项领奖
                if ((complete || isReach || itemStatus == "CAN_AWARD") && !Status.hasFlagToday("d11::award::$sceneId::$did")) {
                    val req = JSONObject().apply {
                        put("activityId", params.optString("activityId", "100260"))
                        put("asac", AsacManager.latestAsac)
                        put("awardIndex", params.optString("awardIndex", "1"))
                        put("deliveryId", did)
                        put("from", "page")
                        put("fromToken", params.optString("fromToken", ""))
                        put("implId", params.optString("implId", ""))
                        put("samplingRate", "0")
                        put("sceneId", sceneId)
                        put("bizCode", params.optString("bizCode", "taoCoin"))
                        put("subBizCode", params.optString("subBizCode", "town"))
                    }
                    val awardKey = "$did:${req.optString("awardIndex")}"
                    val resp = journal.submitOnce(account, "d11-award", sceneId, awardKey) {
                        RequestManager.requestString("mtop.taobao.pentaprism.scene.award", req.toString(), version = "1.0", needEcode = true)
                    }
                    if (resp == null) {
                        logD11Error("双11领奖[$title] 存在待核实记录或存储不可用，未重复发送")
                        continue
                    }
                    val rJson = try { JSONObject(resp) } catch (_: Throwable) { null }
                    val dataObj = rJson?.optJSONObject("data")
                    val ec = dataObj?.optString("errorCode", "") ?: ""
                    val isRepeat = ec.contains("repeat") || resp.contains("AWARD_REPEAT") || resp.contains("all awards have been sent")

                    when {
                        isRepeat -> {
                            Status.setFlagToday("d11::award::$sceneId::$did")
                            journal.resolveForActiveRun(account, "d11-award", sceneId, awardKey)
                            logD11("ℹ️ 活动项[$title] 奖励今日已全部领取过(无需重复领取)")
                        }
                        ec.equals("success", ignoreCase = true) || resp.contains("\"errorCode\":\"success\"") -> {
                            Status.setFlagToday("d11::award::$sceneId::$did")
                            val expectedAward = RewardReceiptExtractor.extractConfiguredFromTaskJson(item.toString(), "能量")
                            val settledAward = RewardReceiptExtractor.extractSettledFromResponse(resp, did, "能量")
                            logD11("✅ 活动项[$title] 领奖请求成功，${RewardReceiptExtractor.formatSettlementTail(settledAward, expectedAward)}")
                        }
                        resp.contains("only_auto_award_allowed") -> {
                            Status.setFlagToday("d11::award::$sceneId::$did")
                            logD11("ℹ️ 活动项[$title] 为自动发放类，跳过手动领取")
                        }
                        resp.contains("task_not_complete") -> {
                            Status.setFlagToday("d11::award::$sceneId::$did")
                            logD11Warn("⚠️ 活动项[$title] 任务未完成，领奖被拒，当日不再重试")
                        }
                        resp.contains("param_invalid") -> {
                            logD11Error("❌ 活动项[$title] 领奖参数错误: ${resp.take(120)}")
                        }
                        else -> {
                            logD11Error("❌ 活动项[$title] 领奖失败: ${resp.take(120)}")
                        }
                    }
                }

                // 2. 累计任务奖励档位 (如 90900 / LINKED 里程碑，典型 10 / 20 / 50 三档)
                //
                // 【设计要点】
                //   a) 按「已完成任务计数」判定达标，而不是只看状态字符串；
                //   b) 必须按档位从低到高依次领取（服务端对乱序领奖会报 param_invalid）；
                //   c) 只读兜底：全部档位扫完后，再重拉一次确认没有漏领；
                //   d) 未达标绝不提前调 award。
                val subList = item.optJSONArray("subList")
                if (subList != null && subList.length() > 0) {

                    // 当前已完成计数：优先用本任务的 progress.times（服务端真实计数）
                    val itemProg = item.optJSONObject("progress")
                    val doneCount = itemProg?.optInt("times", times) ?: times

                    // 把档位收集成可排序的列表（按 awardIndex 升序 = 从低档到高档）
                    val tiers = mutableListOf<Tier>()
                    for (sIdx in 0 until subList.length()) {
                        val subItem = subList.optJSONObject(sIdx) ?: continue
                        val subParams = subItem.optJSONObject("taskParams") ?: continue
                        val sAwardIdx = subParams.optString("awardIndex", "${sIdx + 1}")
                        val threshold = subItem.optString("awardThreshold", "").toIntOrNull() ?: 0
                        val subProg = subItem.optJSONObject("progress")
                        val reachByServer = subProg?.optBoolean("reachLimit", false) == true ||
                                subItem.optBoolean("complete", false) ||
                                subItem.optString("status", "").let {
                                    it == "CURRENT_COMPLETE" || it == "AWARDING" || it.contains("COMPLETE")
                                }
                        tiers.add(
                            Tier(
                                idx = sIdx,
                                awardIdx = sAwardIdx,
                                threshold = threshold,
                                key = "d11::award::$sceneId::${did}_sub_$sAwardIdx",
                                status = subItem.optString("status", ""),
                                params = subParams,
                                reachByServer = reachByServer
                            )
                        )
                    }

                    if (tiers.isNotEmpty()) {
                        logD11("📋 累计任务奖励[$title]: 已完成 $doneCount 个，共 ${tiers.size} 档")
                    }

                    // 按档位升序（低档→高档）依次处理
                    for (tier in tiers.sortedWith(compareBy({ it.threshold.takeIf { t -> t > 0 } ?: Int.MAX_VALUE }, { it.idx }))) {
                        if (RequestManager.isCircuitOpen()) break
                        if (Status.hasFlagToday(tier.key)) continue

                        // 服务端已标记已领/已完成 → 直接记账，不再重复请求
                        if (tier.status == "AWARDED" || tier.status == "RECEIVED" || tier.status == "FINISHED") {
                            Status.setFlagToday(tier.key)
                            continue
                        }

                        // 达标判定：计数达到阈值 或 服务端已确认完成
                        val reached = tier.reachByServer || (tier.threshold > 0 && doneCount >= tier.threshold)
                        if (!reached) {
                            val need = if (tier.threshold > 0) tier.threshold else -1
                            if (need > 0) {
                                logD11("⏳ 累计奖励[$title 第${tier.idx + 1}档(需 $need)] 尚未达标，当前 $doneCount")
                            }
                            continue
                        }

                        val subReq = JSONObject().apply {
                            put("activityId", tier.params.optString("activityId", "100260"))
                            put("asac", AsacManager.latestAsac)
                            put("awardIndex", tier.awardIdx)
                            put("deliveryId", did)
                            put("from", "page")
                            put("fromToken", tier.params.optString("fromToken", ""))
                            put("implId", tier.params.optString("implId", ""))
                            put("samplingRate", "0")
                            put("sceneId", sceneId)
                            put("bizCode", tier.params.optString("bizCode", "taoCoin"))
                            put("subBizCode", tier.params.optString("subBizCode", "town"))
                        }
                        val awardKey = "$did:${tier.awardIdx}"
                        val sResp = journal.submitOnce(account, "d11-award", sceneId, awardKey) {
                            RequestManager.requestString("mtop.taobao.pentaprism.scene.award", subReq.toString(), version = "1.0", needEcode = true)
                        }
                        if (sResp == null) {
                            logD11Error("累计奖励[$title 第${tier.idx + 1}档] 存在待核实记录或存储不可用，未重复发送")
                            continue
                        }
                        val sData = try { JSONObject(sResp).optJSONObject("data") } catch (_: Throwable) { null }
                        val sEc = sData?.optString("errorCode", "") ?: ""
                        val sRepeat = sEc.contains("repeat") || sResp.contains("AWARD_REPEAT") || sResp.contains("all awards have been sent")

                        when {
                            sRepeat -> {
                                Status.setFlagToday(tier.key)
                                journal.resolveForActiveRun(account, "d11-award", sceneId, awardKey)
                                logD11("ℹ️ 累计奖励[$title 第${tier.idx + 1}档] 已领取过(幂等)")
                            }
                            sEc.equals("success", ignoreCase = true) || sResp.contains("\"errorCode\":\"success\"") -> {
                                Status.setFlagToday(tier.key)
                                logD11("✅ 累计奖励[$title 第${tier.idx + 1}档] 领取成功，$ACTUAL_CREDIT_NOTICE")
                            }
                            sResp.contains("only_auto_award_allowed") -> {
                                Status.setFlagToday(tier.key)
                                logD11("ℹ️ 累计奖励[$title 第${tier.idx + 1}档] 为自动发放，跳过手动领取")
                            }
                            sResp.contains("task_not_complete") -> {
                                // 不记当日标记：下一轮/下次还有机会（服务端计数可能是异步入账）
                                logD11Warn("⚠️ 累计奖励[$title 第${tier.idx + 1}档] 服务端仍判未达标，本轮跳过")
                            }
                            sResp.contains("param_invalid") -> {
                                logD11Error("❌ 累计奖励[$title 第${tier.idx + 1}档] 参数错误(awardIndex=${tier.awardIdx}): ${sResp.take(120)}")
                            }
                            else -> {
                                logD11Error("❌ 累计奖励[$title 第${tier.idx + 1}档] 领取失败: ${sResp.take(120)}")
                            }
                        }
                        // 档位之间稍作间隔，避免同一秒连发多条 award 触发风控
                        delay(1200L)
                    }

                    // ---- 只读兜底：全部领完后重拉一次，确认没有漏领 ----
                    try {
                        val verifyModel = refreshSceneModel(sceneId)
                        if (verifyModel != null) {
                            for (vIdx in 0 until verifyModel.length()) {
                                val vItem = verifyModel.getJSONObject(vIdx)
                                val vParams = vItem.optJSONObject("taskParams") ?: continue
                                if (vParams.optString("deliveryId", "") != did) continue
                                val vSubList = vItem.optJSONArray("subList") ?: break
                                val vProg = vItem.optJSONObject("progress")
                                val vDone = vProg?.optInt("times", doneCount) ?: doneCount
                                var stillPending = 0
                                for (vI in 0 until vSubList.length()) {
                                    val vSub = vSubList.optJSONObject(vI) ?: continue
                                    val vP = vSub.optJSONObject("taskParams") ?: continue
                                    val vAwardIdx = vP.optString("awardIndex", "${vI + 1}")
                                    val vKey = "d11::award::$sceneId::${did}_sub_$vAwardIdx"
                                    val vStatus = vSub.optString("status", "")
                                    val vThreshold = vSub.optString("awardThreshold", "").toIntOrNull() ?: 0
                                    val vReached = vSub.optJSONObject("progress")?.optBoolean("reachLimit", false) == true ||
                                            vStatus.contains("COMPLETE") ||
                                            (vThreshold > 0 && vDone >= vThreshold)
                                    val vClaimed = vStatus == "AWARDED" || vStatus == "RECEIVED" || Status.hasFlagToday(vKey)
                                    if (vReached && !vClaimed) {
                                        stillPending++
                                        logD11Warn("⚠️ 累计奖励[$title 第${vI + 1}档] 已达标但仍未领取，下次运行会重试")
                                    }
                                }
                                if (stillPending == 0) {
                                    logD11("✅ 累计奖励[$title] 全部达标档位已领取完毕 (已完成 $vDone 个)")
                                }
                                break
                            }
                        }
                    } catch (_: Throwable) {}
                }
            }
        } catch (e: Throwable) {
            logD11Warn("双11奖励领取异常: ${e.message}")
        }
    }

    /** 仅用于结算前展示任务配置中的期望奖励，不代表实际到账。 */
    private fun extractConfiguredD11Reward(taskItem: JSONObject): String {
        val rewards = taskItem.optJSONArray("rewards")
        if (rewards != null) {
            for (i in 0 until rewards.length()) {
                val result = rewards.optJSONObject(i)?.optJSONObject("result") ?: continue
                val unit = result.optString("unit", "能量").ifEmpty { "能量" }
                val count = result.optString("displayMaxCount", "")
                    .ifEmpty { result.optString("maxCount", "") }
                    .ifEmpty { result.optString("amount", "") }
                if (count.isNotEmpty() && count != "0") return "$count $unit"
            }
        }
        val assets = taskItem.optJSONObject("assets") ?: return ""
        return assets.optString("awardText", "").ifEmpty { assets.optString("subTitle", "") }
    }
}
