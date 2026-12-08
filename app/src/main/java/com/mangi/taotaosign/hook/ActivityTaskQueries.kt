package com.mangi.taotaosign.hook

import com.mangi.taotaosign.hook.rpc.debug.ActivityTaskList
import com.mangi.taotaosign.util.maps.UserMap
import com.mangi.taotaosign.task.ActivitySnapshotStore
import com.mangi.taotaosign.task.SelectedActivityTask
import kotlinx.serialization.json.*
import org.json.JSONObject

/** Invoked only by the signature-protected receiver; never issues task or award requests. */
internal object ActivityTaskQueries {
    fun read(category: String): Pair<Boolean, String> {
        val loader = ApplicationHook.classLoader ?: return false to "查询失败：淘宝模块未就绪"
        val before = AccountProbe.consistentUser(loader) ?: return false to "查询失败：淘宝账号未确认"
        val generation = UserMap.accountGeneration
        val result = fetch(category)
        if (!result.first) return result
        if (before != UserMap.currentUid || generation != UserMap.accountGeneration || AccountProbe.consistentUser(loader) != before)
            return false to "查询失败：淘宝账号已变化，请重新查询"
        val lines = ActivityTaskList.summarize(result.second)
        val items = rawItems(result.second) ?: return false to "查询失败：任务列表无法解析"
        val browseDescriptions = items.mapNotNull { SelectedActivityTask.describe(it) }
        val jumpDescriptions = items.mapNotNull { raw ->
            if (SelectedActivityTask.describe(raw) == null) SelectedActivityTask.describeJump(raw) else null
        }
        val allDescriptions = browseDescriptions + jumpDescriptions
        val bindings = ActivitySnapshotStore.forCategory(category) ?: return false to "查询失败：不支持的活动"
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val browseTokens = browseDescriptions.filter { description ->
            allDescriptions.count { it.id == description.id } == 1 && SelectedActivityTask.select(items, description) != null
        }.associate { d -> d.id to bindings.issueFlexible(before, generation, d.title, d.id, d.fingerprint, nowMs) }
        val jumpTokens = jumpDescriptions.filter { description ->
            allDescriptions.count { it.id == description.id } == 1 && SelectedActivityTask.selectJump(items, description) != null
        }.associate { d -> d.id to bindings.issueFlexible(before, generation, d.title, d.id, d.fingerprint, nowMs) }
        return true to lines.map { line ->
            val id = Regex(" \\| ID=([0-9]{1,24})$").find(line)?.groupValues?.get(1)
            val browseToken = id?.let { browseTokens[it] }
            val jumpToken = id?.let { jumpTokens[it] }
            when {
                browseToken != null -> "$line | 入口=$browseToken | 类型=浏览"
                jumpToken != null -> "$line | 入口=$jumpToken | 类型=虚假跳转"
                else -> {
                    val candidates = items.filter { raw ->
                        runCatching { Json.parseToJsonElement(raw).jsonObject["taskParams"]?.jsonObject?.get("deliveryId")?.jsonPrimitive?.contentOrNull == id }.getOrDefault(false)
                    }
                    val reason = if (candidates.size == 1) SelectedActivityTask.unavailableReason(candidates.single())
                        else "任务 ID 缺失或不唯一，请刷新列表"
                    "$line | 原因=$reason"
                }
            }
        }.joinToString("\n")
    }

    /** Never returns its raw response outside the host process. */
    fun fetch(category: String): Pair<Boolean, String> {
        val loader = ApplicationHook.classLoader ?: return false to "查询失败：淘宝模块未就绪"
        val before = AccountProbe.consistentUser(loader) ?: return false to "查询失败：淘宝账号未确认"
        val generation = UserMap.accountGeneration
        if (before != UserMap.currentUid) return false to "查询失败：账号状态不一致，请重新打开淘宝"
        if (RequestManager.isCircuitOpen()) return false to "查询失败：请求保护已开启，请稍后重试"
        val req = JSONObject()
        val method = when (category) {
            "coin" -> {
                req.put("sceneId", "2141").put("from", "tmnc").put("bizCode", "taoCoin")
                    .put("subBizCode", "town").put("extendParams", "{}")
                if (AsacManager.latestAsac.isNotEmpty()) req.put("asac", AsacManager.latestAsac)
                "mtop.coingame.town.task2"
            }
            "farm" -> {
                val extend = JSONObject().put("SCENEWIDGET-ISSUPPORT", "true").put("isIconSupport", "true")
                    .put("isIconAddButtonShowing", "true").put("hd_from", "tmall_farm_shouye")
                req.put("sceneId", "5387").put("asac", AsacManager.latestAsac).put("extendParams", extend.toString())
                "mtop.taobao.pentaprism.scene.query"
            }
            else -> return false to "查询失败：不支持的活动"
        }
        val response = RequestManager.requestString(method, req.toString(), version = "1.0", needEcode = category == "coin", tryCount = 1)
        if (UserMap.accountGeneration != generation || UserMap.currentUid != before || AccountProbe.consistentUser(loader) != before)
            return false to "查询失败：淘宝账号已变化，请重新查询"
        val lines = ActivityTaskList.summarize(response)
        return if (lines.firstOrNull().orEmpty().startsWith("查询失败")) false to lines.joinToString("\n") else true to response
    }

    fun rawItems(response: String): List<String>? = try {
        val model = (Json.parseToJsonElement(response) as? JsonObject)?.get("data")?.jsonObject?.get("model")
        when (model) {
            is JsonArray -> model.mapNotNull { (it as? JsonObject)?.toString() }
            is JsonObject -> listOf(model.toString())
            else -> null
        }
    } catch (_: Exception) { null }
}
