package com.mangi.taotaosign.task

/**
 * Detects Taobao Coin "1-coin" risk-control downgrade either from panel task reward configs
 * or from confirmed settlement receipts, allowing tasks to pause safely to protect the account.
 */
internal object CoinDowngradeGuard {

    data class PanelRewardSample(
        val id: String,
        val title: String,
        val numericAmount: Long,
        val unit: String
    )

    private fun isCoinUnit(unit: String): Boolean =
        unit.contains("金币") || unit.equals("coin", ignoreCase = true)

    fun detectPanelDowngrade(samples: List<PanelRewardSample>): String? {
        val coinSamples = samples.filter { isCoinUnit(it.unit) && it.numericAmount > 0L }
        val oneCoin = coinSamples.filter { it.numericAmount == 1L }
        if (oneCoin.size >= 2) {
            val preview = oneCoin.take(3).joinToString("、") { it.title }
            return "面板发现 ${oneCoin.size} 项常规任务奖励降为 1 淘金币（$preview）"
        }
        return null
    }

    fun isSettledOneCoin(settled: RewardReceiptExtractor.SettledReward?): Boolean {
        if (settled == null || !settled.isConfirmedSent) return false
        return isCoinUnit(settled.unit) && settled.numericAmount == 1L
    }

    fun shouldTripOnSettlement(
        downgradedHits: Int,
        expected: RewardReceiptExtractor.ConfiguredReward?,
        settled: RewardReceiptExtractor.SettledReward?
    ): Boolean {
        if (!isSettledOneCoin(settled)) return false
        val expectedAmount = expected?.numericAmount ?: 0L
        return downgradedHits >= 2 || expectedAmount >= 5L
    }
}
