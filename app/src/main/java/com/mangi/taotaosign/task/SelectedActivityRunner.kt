package com.mangi.taotaosign.task

import com.mangi.taotaosign.hook.AccountProbe
import com.mangi.taotaosign.hook.ActivityTaskQueries
import com.mangi.taotaosign.hook.ApplicationHook
import com.mangi.taotaosign.util.maps.UserMap

/** Selection only: never calls the enclosing category's sign or award stages. */
internal object SelectedActivityRunner {
    suspend fun run(category: String, bound: D11BoundTask) {
        fun valid(): Boolean {
            val loader = ApplicationHook.classLoader ?: return false
            return UserMap.currentUid == bound.account && UserMap.accountGeneration == bound.generation &&
                TaskRunState.isRunning() && TaskRunState.allowsAccount(bound.account) &&
                AccountProbe.consistentUser(loader) == bound.account
        }
        val fingerprint = bound.fingerprint ?: error("任务快照不可用，请重新查询")
        val selected = SelectedActivityTask.Description(bound.id, bound.title, fingerprint)
        val ok = if (valid()) {
            val response = ActivityTaskQueries.fetch(category)
            val items = if (!response.first) null else ActivityTaskQueries.rawItems(response.second)
            if (items != null && valid()) {
                val browseRaw = SelectedActivityTask.select(items, selected)
                val jumpRaw = if (browseRaw == null) SelectedActivityTask.selectJump(items, selected) else null
                val targetRaw = browseRaw ?: jumpRaw
                if (targetRaw != null && valid()) {
                    val isJumpSelected = jumpRaw != null
                    when (category) {
                        "coin" -> CoinTask().runSelectedTask(targetRaw, isJumpSelected = isJumpSelected, ::valid)
                        "farm" -> if (isJumpSelected) FarmTask().runSelectedJump(targetRaw, ::valid) else FarmTask().runSelectedBrowse(targetRaw, ::valid)
                        else -> error("不支持的任务类型")
                    }
                    true
                } else false
            } else false
        } else false
        check(ok) { "账号或任务信息已变化，请刷新列表并重新确认" }
    }
}
