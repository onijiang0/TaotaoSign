package com.mangi.taotaosign.task

import com.mangi.taotaosign.util.FakeJumpCoordinator
import com.mangi.taotaosign.util.InteractiveTaskFilter
import com.mangi.taotaosign.util.TradeTaskFilter
import kotlinx.serialization.json.*

/** Identifies captured, unfinished browse or fake-jump tasks for single-item debugging. */
internal object SelectedActivityTask {
    data class Description(val id: String, val title: String, val fingerprint: String)
    private fun obj(raw: String): JsonObject? = try { Json.parseToJsonElement(raw) as? JsonObject } catch (_: Exception) { null }
    private fun JsonObject.value(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun capturedId(raw: String): String? = (obj(raw)?.get("taskParams") as? JsonObject)?.value("deliveryId")
        ?.takeIf { it.matches(Regex("[0-9]{1,24}")) }

    fun unavailableReason(raw: String): String {
        val item = obj(raw) ?: return "任务信息不完整，请刷新列表"
        val params = item["taskParams"] as? JsonObject ?: return "任务信息不完整，请刷新列表"
        val assets = item["assets"] as? JsonObject ?: return "任务信息不完整，请刷新列表"
        val progress = item["progress"] as? JsonObject ?: return "任务已完成或进度不可用，请刷新列表"
        val times = (progress["times"] as? JsonPrimitive)?.intOrNull
        val max = (progress["maxTimes"] as? JsonPrimitive)?.intOrNull
        if (times == null || max == null || times < 0 || max <= 0 || times >= max ||
            (progress["reachLimit"] as? JsonPrimitive)?.booleanOrNull == true ||
            (item["complete"] as? JsonPrimitive)?.booleanOrNull == true) return "任务已完成或进度不可用，请刷新列表"
        val type = params.value("taskType").ifBlank { item.value("taskType") }
        val title = assets.value("title")
        if (type.contains("sign", true) || type.contains("process", true) || title.contains("签到") || title.contains("领奖") || title.contains("礼包"))
            return "签到或奖励任务不在浏览单项入口中"
        if (type == "task_jump") return "跳转链路尚未确认；可开启全量抓取并手动完成一次，供分析接入"
        if (type == "task_open" || type == "system_task_open" || assets.value("actionType").contains("SWITCH"))
            return "外部应用跳转尚未接入；需抓取实际跳转和返回过程"
        if (type !in setOf("task_browse", "system_task_browse")) return "该任务类型尚未接入；需先分析实际任务流程"
        return "任务目标、进度或执行条件无法安全确认，请刷新列表"
    }

    fun describe(raw: String): Description? {
        val item = obj(raw) ?: return null
        val params = item["taskParams"] as? JsonObject ?: return null
        val assets = item["assets"] as? JsonObject ?: return null
        val progress = item["progress"] as? JsonObject ?: return null
        val times = (progress["times"] as? JsonPrimitive)?.intOrNull ?: return null
        val max = (progress["maxTimes"] as? JsonPrimitive)?.intOrNull ?: return null
        if (times < 0 || max <= 0 || times >= max || (progress["reachLimit"] as? JsonPrimitive)?.booleanOrNull == true ||
            (item["complete"] as? JsonPrimitive)?.booleanOrNull == true ||
            progress.value("status") in setOf("COMPLETE", "CURRENT_COMPLETE", "FINISHED", "AWARDING", "AWARDED", "RECEIVED") ||
            item.value("status") in setOf("CAN_AWARD", "WAIT_AWARD", "COMPLETE", "FINISHED")) return null
        val id = capturedId(raw) ?: return null
        val title = assets.value("title").trim().takeIf { it.isNotBlank() } ?: return null
        val paramType = params.value("taskType")
        val itemType = item.value("taskType")
        if (paramType.isNotBlank() && itemType.isNotBlank() && paramType != itemType) return null
        val type = paramType.ifBlank { itemType }
        if (type !in setOf("task_browse", "system_task_browse")) return null
        val mode = item.value("assetsMode")
        val action = assets.value("action")
        val actionType = assets.value("actionType")
        val desc = assets.value("desc")
        if (actionType !in setOf("VISIT", "PLAINVISIT") || !action.startsWith("https://")) return null
        if (listOf("去", "打开", "分享", "助力", "邀请", "游戏", "答题", "问答", "玩一玩", "玩玩", "支付宝", "快手", "美团", "头条", "趣头条", "菜鸟", "百度", "闲鱼", "蚂蚁庄园").any { title.contains(it) }) return null
        if (listOf("share", "game", "goofish.com", "render.alipay.com").any { action.contains(it, ignoreCase = true) }) return null
        if ((assets["extra"] as? JsonObject)?.value("androidAppName")?.isNotBlank() == true) return null
        if (title.contains("签到") || title.contains("礼包") || title.contains("领奖") || mode.equals("LINKED", true)) return null
        if (InteractiveTaskFilter.isInteractiveTask(type, actionType, action, title, desc, mode) ||
            TradeTaskFilter.isTradeTask(type, actionType, action, title, desc, mode)) return null
        val identity = D11TaskIdentity.fingerprint(raw) ?: return null
        val fingerprint = identity + ":" + item.value("id")
        return Description(id, title, fingerprint)
    }

    fun select(items: List<String>, selected: Description): String? {
        val matches = items.filter { capturedId(it) == selected.id }
        val raw = matches.singleOrNull() ?: return null
        return raw.takeIf { describe(it) == selected }
    }

    fun describeJump(raw: String): Description? {
        val item = obj(raw) ?: return null
        val params = item["taskParams"] as? JsonObject ?: return null
        val assets = item["assets"] as? JsonObject ?: return null
        val progress = item["progress"] as? JsonObject ?: return null
        val times = (progress["times"] as? JsonPrimitive)?.intOrNull ?: return null
        val max = (progress["maxTimes"] as? JsonPrimitive)?.intOrNull ?: return null
        if (times < 0 || max <= 0 || times >= max || (progress["reachLimit"] as? JsonPrimitive)?.booleanOrNull == true ||
            (item["complete"] as? JsonPrimitive)?.booleanOrNull == true ||
            progress.value("status") in setOf("COMPLETE", "CURRENT_COMPLETE", "FINISHED", "AWARDING", "AWARDED", "RECEIVED") ||
            item.value("status") in setOf("CAN_AWARD", "WAIT_AWARD", "COMPLETE", "FINISHED")) return null
        val id = capturedId(raw) ?: return null
        val title = assets.value("title").trim().takeIf { it.isNotBlank() } ?: return null
        val paramType = params.value("taskType")
        val itemType = item.value("taskType")
        if (paramType.isNotBlank() && itemType.isNotBlank() && paramType != itemType) return null
        val type = paramType.ifBlank { itemType }
        val mode = item.value("assetsMode")
        val action = assets.value("action")
        val actionType = assets.value("actionType")
        val desc = assets.value("desc")
        val androidAppName = (assets["extra"] as? JsonObject)?.value("androidAppName").orEmpty()

        if (type.contains("sign", true) || type.contains("process", true) ||
            title.contains("签到") || title.contains("礼包") || title.contains("领奖") || mode.equals("LINKED", true)) {
            return null
        }
        if (TradeTaskFilter.isTradeTask(type, actionType, action, title, desc, mode) ||
            mode.equals("PURCHASE", true)) return null
        if (type.contains("exchange", true) || actionType.contains("EXCHANGE", true) ||
            title.contains("换能量") || title.contains("积分换")) return null
        if (type.contains("share", true) || actionType.contains("SHARE", true) || action.contains("share", true) ||
            title.contains("助力") || title.contains("拉人") || title.contains("邀请")) return null
        if (type.contains("customize", true) || actionType.contains("NPC", true) || actionType.contains("GAME", true) ||
            action.contains("game", true) || title.contains("游戏") || title.contains("玩一玩") ||
            title.contains("修仙") || title.contains("打卡领手机")) return null
        if (InteractiveTaskFilter.isInteractiveTask(type, actionType, action, title, desc, mode)) return null

        val isExternalTitle = listOf("快手", "美团", "头条", "趣头条", "菜鸟", "百度", "闲鱼", "支付宝", "蚂蚁庄园")
            .any { title.contains(it) }
        val isJumpEligible = type in setOf("task_jump", "task_open", "system_task_open") ||
            actionType.contains("SWITCH", true) ||
            FakeJumpCoordinator.isDispatchableExternalScheme(action) ||
            androidAppName.isNotBlank() ||
            isExternalTitle
        if (!isJumpEligible) return null

        val identity = D11TaskIdentity.fingerprintJump(raw) ?: return null
        val fingerprint = identity + ":" + item.value("id")
        return Description(id, title, fingerprint)
    }

    fun selectJump(items: List<String>, selected: Description): String? {
        val matches = items.filter { capturedId(it) == selected.id }
        val raw = matches.singleOrNull() ?: return null
        return raw.takeIf { describeJump(it) == selected }
    }

    suspend fun execute(selected: Description, fetch: suspend () -> List<String>?, valid: () -> Boolean,
                        runSelected: suspend (String) -> Unit): Boolean {
        if (!valid()) return false
        val items = fetch() ?: return false
        if (!valid()) return false
        val raw = select(items, selected) ?: return false
        if (!valid()) return false
        runSelected(raw)
        return true
    }

    suspend fun executeJump(selected: Description, fetch: suspend () -> List<String>?, valid: () -> Boolean,
                            runSelected: suspend (String) -> Unit): Boolean {
        if (!valid()) return false
        val items = fetch() ?: return false
        if (!valid()) return false
        val raw = selectJump(items, selected) ?: return false
        if (!valid()) return false
        runSelected(raw)
        return true
    }
}

/** Separate capability stores prevent using a farm token as a coin token or vice versa. */
internal object ActivitySnapshotStore {
    val coin = D11SnapshotBinding()
    val farm = D11SnapshotBinding()
    fun forCategory(category: String) = when (category) {
        "coin" -> coin
        "farm" -> farm
        else -> null
    }
}
