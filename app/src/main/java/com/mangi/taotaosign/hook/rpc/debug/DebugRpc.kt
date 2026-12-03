package com.mangi.taotaosign.hook.rpc.debug

import com.mangi.taotaosign.hook.RequestManager
import com.mangi.taotaosign.hook.ApplicationHook
import com.mangi.taotaosign.util.Log
import org.json.JSONObject

/**
 * 调试 RPC：直接透传 method/data 调用 mtop，用于 UI 上的 RPC 测试
 */
class DebugRpc {

    companion object {
        private const val TAG = "DebugRpc"
    }

    fun start(method: String?, data: String?, type: String?, onSafeResult: ((String) -> Unit)? = null) {
        try {
            if (type == "safe_d11_snapshot_compare") {
                if (method != "mtop.taobao.pentaprism.scene.query" || data != "8917") {
                    Log.record(TAG, "快照只读诊断：参数无效")
                    return
                }
                val loader = ApplicationHook.classLoader ?: run {
                    Log.record(TAG, "快照只读诊断：宿主未初始化")
                    return
                }
                val before = com.mangi.taotaosign.hook.AccountProbe.consistentUser(loader)
                val generation = com.mangi.taotaosign.util.maps.UserMap.accountGeneration
                fun sessionValid() = before != null && before == com.mangi.taotaosign.hook.AccountProbe.consistentUser(loader) &&
                    before == com.mangi.taotaosign.util.maps.UserMap.currentUid && generation == com.mangi.taotaosign.util.maps.UserMap.accountGeneration
                if (!sessionValid()) {
                    Log.record(TAG, "快照只读诊断：账号状态无法核验")
                    return
                }
                val query = JSONObject().put("sceneId", data).put("bizCode", "taoCoin")
                    .put("subBizCode", "town").put("from", "page").toString()
                fun readModel(): org.json.JSONArray? {
                    val raw = RequestManager.requestString(method, query, version = "1.0", needEcode = true, tryCount = 1)
                    if (D11ReadOnlyProgress.summarize(raw).firstOrNull()?.startsWith("查询失败") != false) return null
                    return runCatching { JSONObject(raw).optJSONObject("data")?.optJSONArray("model") }.getOrNull()
                }
                val first = readModel()
                if (first == null || !sessionValid()) {
                    Log.record(TAG, "快照只读诊断：首次查询失败或账号变化")
                    return
                }
                val second = readModel()
                if (second == null || !sessionValid()) {
                    Log.record(TAG, "快照只读诊断：复查失败或账号变化")
                    return
                }
                val objects = (0 until second.length()).mapNotNull { second.optJSONObject(it) }
                val titles = objects.map { it.optJSONObject("assets")?.optString("title", "")?.trim().orEmpty() }
                val ids = objects.map { it.optJSONObject("taskParams")?.optString("deliveryId", "").orEmpty() }
                var count = 0
                for (i in 0 until first.length()) {
                    val item = first.optJSONObject(i) ?: continue
                    val title = item.optJSONObject("assets")?.optString("title", "")?.trim().orEmpty()
                    if (title !in setOf("好物沉浸看", "好物随心逛")) continue
                    count++
                    val id = item.optJSONObject("taskParams")?.optString("deliveryId", "").orEmpty()
                    val firstIds = (0 until first.length()).map { first.optJSONObject(it)?.optJSONObject("taskParams")?.optString("deliveryId", "").orEmpty() }
                    val result = if (id.isBlank()) "INVALID" else if (firstIds.count { it == id } != 1) "FIRST_ID_DUPLICATE"
                        else com.mangi.taotaosign.task.D11SnapshotDiagnosis.classify(titles, ids, title, id)
                    val match = if (ids.count { it == id } == 1 && id.isNotBlank()) objects[ids.indexOf(id)] else null
                    fun semantic(o: JSONObject) = listOf(o.optJSONObject("taskParams")?.optString("taskType", o.optString("taskType", "")).orEmpty(), o.optString("assetsMode", ""), o.optJSONObject("assets")?.optString("actionType", "").orEmpty(), o.optJSONObject("assets")?.optString("action", "").orEmpty())
                    val detail = if (match == null) "无法比较" else {
                        val a = semantic(item)
                        val b = semantic(match)
                        val comparison = com.mangi.taotaosign.task.D11SnapshotDiagnosis.compareDetails(
                            a[0], a[1], a[2], a[3], b[0], b[1], b[2], b[3])
                        val labels = listOf("任务类型", "任务模式", "动作类型", "地址主体", "查询参数", "地址片段")
                        val keyChanges = com.mangi.taotaosign.task.D11SnapshotDiagnosis.changedQueryKeys(a[3], b[3])
                        labels.zip(comparison).joinToString(" ") { (label, state) -> "$label=$state" } + " 参数键变化=$keyChanges"
                    }
                    Log.record(TAG, "快照只读诊断：$title 分类=$result $detail")
                }
                if (count == 0) Log.record(TAG, "快照只读诊断：首次列表无可诊断的目标任务")
                Log.record(TAG, "快照只读诊断：结束（仅查询，未运行任务）")
                return
            }
            if (type == "safe_coin_fields") {
                val cacheDir = ApplicationHook.appContext?.codeCacheDir
                if (cacheDir == null || !CoinReadOnlyAccess.consume(cacheDir.resolve("coin-readonly-once.token"), data)) {
                    onSafeResult?.invoke("查询失败：未获单次授权")
                    Log.record(TAG, "金币只读字段查询：未获单次授权")
                    return
                }
                val query = when (method) {
                    "mtop.coingame.town.coin.bill.summary" -> JSONObject().put("type", "2")
                    "mtop.matrixexchange.user.detail.list" -> {
                        val now = System.currentTimeMillis()
                        JSONObject().put("tabType", "0").put("pageNum", "1")
                            .put("needMonthDetails", "false")
                            .put("gmtBegin", (now - 90L * 24 * 60 * 60 * 1000).toString())
                            .put("gmtEnd", now.toString())
                    }
                    else -> {
                        onSafeResult?.invoke("查询失败：不支持的接口")
                        Log.record(TAG, "金币只读字段查询：不支持的接口")
                        return
                    }
                }
                CoinSensitiveCaptureGuard.enter()
                val response = try {
                    RequestManager.requestString(method, query.toString(), version = "1.0", tryCount = 1)
                } finally {
                    CoinSensitiveCaptureGuard.leave()
                }
                val kind = if (method == "mtop.coingame.town.coin.bill.summary") "balance" else "details"
                val safe = CoinReadOnlyFields.summarize(kind, response)
                Log.record(TAG, "金币只读字段查询：$kind\n$safe")
                onSafeResult?.invoke(safe)
                return
            }
            if (type == "safe_d11_progress" || type == "safe_d11_bound_progress") {
                if (!com.mangi.taotaosign.task.D11Season.isOpen()) {
                    onSafeResult?.invoke(com.mangi.taotaosign.task.D11Season.OUTSIDE_WINDOW)
                    return
                }
                if (com.mangi.taotaosign.model.Model.getModel(com.mangi.taotaosign.task.D11Task::class.java)?.isEnable != true) {
                    onSafeResult?.invoke("双11总开关已关闭，已跳过查询")
                    return
                }
                if (method != "mtop.taobao.pentaprism.scene.query" || data == null || !data.matches(Regex("[0-9]{1,12}"))) {
                    Log.record(TAG, "双11只读查询参数无效")
                    onSafeResult?.invoke("查询失败：参数无效")
                    return
                }
                val query = JSONObject().put("sceneId", data).put("bizCode", "taoCoin")
                    .put("subBizCode", "town").put("from", "page")
                val loader = ApplicationHook.classLoader
                val before = if (type == "safe_d11_bound_progress" && loader != null) com.mangi.taotaosign.hook.AccountProbe.consistentUser(loader) else null
                val generation = com.mangi.taotaosign.util.maps.UserMap.accountGeneration
                val response = RequestManager.requestString(method, query.toString(), version = "1.0", needEcode = true)
                Log.record(TAG, "双11只读查询开始：场景 $data")
                val lines = D11ReadOnlyProgress.summarize(response)
                lines.forEach { Log.record(TAG, "双11只读：$it") }
                Log.record(TAG, "双11只读查询结束")
                val after = if (before != null && loader != null) com.mangi.taotaosign.hook.AccountProbe.consistentUser(loader) else null
                val safeAccount = before != null && before == after && before == com.mangi.taotaosign.util.maps.UserMap.currentUid && generation == com.mangi.taotaosign.util.maps.UserMap.accountGeneration
                val result = if (type == "safe_d11_bound_progress" && safeAccount) {
                    val model = runCatching { JSONObject(response).optJSONObject("data")?.optJSONArray("model") }.getOrNull()
                    val rows = (0 until (model?.length() ?: 0)).mapNotNull { i ->
                        val obj = model?.optJSONObject(i) ?: return@mapNotNull null
                        val title = obj.optJSONObject("assets")?.optString("title", "")?.trim().orEmpty()
                        val id = obj.optJSONObject("taskParams")?.optString("deliveryId", "").orEmpty()
                        if (title.isBlank() || !id.matches(Regex("[0-9]{1,24}"))) null else Triple(title, id, obj)
                    }
                    val allIds = (0 until (model?.length() ?: 0)).map { i -> model?.optJSONObject(i)?.optJSONObject("taskParams")?.optString("deliveryId", "").orEmpty() }
                    val tokens = rows.filter { (title, id, _) -> rows.count { it.first == title } == 1 && allIds.count { it == id } == 1 }
                        .mapNotNull { (title, id, obj) ->
                            val fingerprint = com.mangi.taotaosign.task.D11TaskIdentity.fingerprint(obj.toString())
                            if (fingerprint != null) {
                                id to (com.mangi.taotaosign.task.D11SnapshotStore.bindings.issueFlexible(before, generation, title, id, fingerprint, android.os.SystemClock.elapsedRealtime()) to "浏览")
                            } else null
                        }.toMap()
                    lines.map { line ->
                        val id = Regex(" \\| ID=([0-9]{1,24})$").find(line)?.groupValues?.get(1)
                        val token = id?.let { tokens[it] }
                        if (token == null) line else "$line | 入口=${token.first} | 类型=${token.second}"
                    }
                } else if (type == "safe_d11_bound_progress") lines + "账号状态无法核验，单项运行不可用" else lines
                onSafeResult?.invoke(result.joinToString("\n"))
                return
            }
            if (method.isNullOrBlank()) {
                Log.record(TAG, "缺少 method 参数")
                return
            }
            val finalData = if (data.isNullOrBlank()) "{}" else data
            Log.record(TAG, "RPC测试开始: method=$method type=$type")
            val result = RequestManager.requestString(method, finalData)
            if (type == "safe_status") {
                Log.record(TAG, "只读查询响应状态: $method " + if (result.isNullOrBlank() || result.trim() == "null") "空响应" else "已返回非空响应（正文已隐藏）")
            } else if (result.isNullOrBlank()) {
                Log.record(TAG, "RPC测试无返回: $method")
            } else {
                Log.record(TAG, "RPC测试结果: $method -> ${JSONObject(result).toString(2)}")
            }
        } catch (t: Throwable) {
            if (type == "safe_d11_snapshot_compare") Log.record(TAG, "快照只读诊断：宿主查询异常（正文已隐藏）")
            else if (type == "safe_coin_fields") Log.record(TAG, "金币只读字段查询失败：宿主请求异常")
            else Log.printStackTrace(TAG, "RPC测试失败", t)
            if (type == "safe_d11_progress" || type == "safe_d11_bound_progress" || type == "safe_coin_fields") onSafeResult?.invoke("查询失败：宿主请求异常，请查看日志")
        }
    }
}
