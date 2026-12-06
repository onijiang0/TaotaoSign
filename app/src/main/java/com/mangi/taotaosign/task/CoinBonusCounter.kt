package com.mangi.taotaosign.task

import org.json.JSONObject

/**
 * 直接从 task2 的累计奖励项（89233 / LINKED）读取当前已完成任务数与未领取档位门槛（如 5 / 10 / 20），
 * 供 CoinTask 在开局已达标或浏览中途刚跨过档位时立即触发领奖，无需干等整轮结束。
 */
internal object CoinBonusCounter {
    data class State(
        val hasBonusItem: Boolean,
        val completedCount: Int,
        val unclaimedThresholds: List<Int>
    )

    fun extractState(model: List<JSONObject>): State {
        var found = false
        var maxCompleted = 0
        val unclaimed = mutableListOf<Int>()

        for (t in model) {
            val id = t.optString("id", "")
            val assetsMode = t.optString("assetsMode", "")
            val subList = t.optJSONArray("subList")
            if (subList == null || (id != "89233" && assetsMode != "LINKED")) continue
            found = true

            for (j in 0 until subList.length()) {
                val sub = subList.optJSONObject(j) ?: continue
                val threshold = sub.optInt("awardThreshold", 0)
                val completed = sub.optJSONArray("proceeds")?.length() ?: 0
                if (completed > maxCompleted) maxCompleted = completed

                val status = sub.optString("status", "")
                val rewardObj = sub.optJSONArray("rewards")?.optJSONObject(0)
                val isSent = rewardObj?.optString("errorCode", "") == "SENT" ||
                    rewardObj?.optBoolean("win", false) == true
                val alreadyClaimed = status == "AWARDED" || status == "RECEIVED" || status == "FINISHED" || isSent
                if (!alreadyClaimed && threshold > 0) {
                    unclaimed.add(threshold)
                }
            }
        }
        return State(
            hasBonusItem = found,
            completedCount = maxCompleted,
            unclaimedThresholds = unclaimed.distinct().sorted()
        )
    }

    fun shouldTriggerBonusCheck(currentCompleted: Int, unclaimedThresholds: List<Int>): Boolean {
        return unclaimedThresholds.any { currentCompleted >= it }
    }

    fun remainingAfterCheck(currentCompleted: Int, unclaimedThresholds: List<Int>): List<Int> {
        return unclaimedThresholds.filter { it > currentCompleted }
    }
}
