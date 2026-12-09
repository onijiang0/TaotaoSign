package com.mangi.taotaosign.task

/**
 * Pure Kotlin helpers for CoinTask multi-round key indexing and concise bonus log formatting.
 */
internal object CoinLogFormatting {

    fun browseRunKey(itemId: String, baseTimes: Int, offset: Int): String {
        val roundIndex = baseTimes.coerceAtLeast(0) + offset.coerceAtLeast(0)
        return "coin::browse::$itemId::$roundIndex"
    }

    fun pendingRoundIndex(baseTimes: Int, offset: Int): Int =
        (baseTimes.coerceAtLeast(0) + offset.coerceAtLeast(0)).coerceIn(0, 2)

    fun formatBonusTierLabel(awardIndex: String): String = when (awardIndex.trim()) {
        "1" -> "第一档"
        "2" -> "第二档"
        "3" -> "第三档"
        "4" -> "第四档"
        "5" -> "第五档"
        else -> "第${awardIndex.trim()}档"
    }

    fun formatBonusClaimedLine(awardIndex: String, coinAmount: String): String {
        val tier = formatBonusTierLabel(awardIndex)
        val reward = if (coinAmount.isNotBlank()) "${coinAmount.trim()}淘金币" else "奖励"
        return "${tier}（${reward}），已领取（跳过）"
    }
}
