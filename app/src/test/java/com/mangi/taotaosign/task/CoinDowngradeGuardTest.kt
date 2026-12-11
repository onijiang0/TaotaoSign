package com.mangi.taotaosign.task

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoinDowngradeGuardTest {

    @Test
    fun `detectPanelDowngrade stays null for single 1-coin task and triggers on 2 or more`() {
        val single = listOf(
            CoinDowngradeGuard.PanelRewardSample("1", "任务A", 1L, "淘金币"),
            CoinDowngradeGuard.PanelRewardSample("2", "任务B", 30L, "淘金币")
        )
        assertNull(CoinDowngradeGuard.detectPanelDowngrade(single))

        val multiple = listOf(
            CoinDowngradeGuard.PanelRewardSample("1", "逛店铺", 1L, "淘金币"),
            CoinDowngradeGuard.PanelRewardSample("2", "浏览好物", 1L, "淘金币")
        )
        val msg = CoinDowngradeGuard.detectPanelDowngrade(multiple)
        assertNotNull(msg)
        assertTrue(msg!!.contains("2 项"))
    }

    @Test
    fun `shouldTripOnSettlement trips immediately when expected was normal and actual is 1`() {
        val expected = RewardReceiptExtractor.ConfiguredReward("30", 30L, "淘金币")
        val oneCoin = RewardReceiptExtractor.SettledReward("1", 1L, "淘金币", isConfirmedSent = true, rawTimeMs = null)
        assertTrue(CoinDowngradeGuard.shouldTripOnSettlement(downgradedHits = 1, expected = expected, settled = oneCoin))
    }

    @Test
    fun `shouldTripOnSettlement trips on second hit when expected is 1 or null`() {
        val expectedOne = RewardReceiptExtractor.ConfiguredReward("1", 1L, "淘金币")
        val oneCoin = RewardReceiptExtractor.SettledReward("1", 1L, "淘金币", isConfirmedSent = true, rawTimeMs = null)
        assertFalse(CoinDowngradeGuard.shouldTripOnSettlement(downgradedHits = 1, expected = expectedOne, settled = oneCoin))
        assertTrue(CoinDowngradeGuard.shouldTripOnSettlement(downgradedHits = 2, expected = expectedOne, settled = oneCoin))
    }

    @Test
    fun `shouldTripOnSettlement does not trip on normal 30-coin settlement`() {
        val expected = RewardReceiptExtractor.ConfiguredReward("30", 30L, "淘金币")
        val normalCoin = RewardReceiptExtractor.SettledReward("30", 30L, "淘金币", isConfirmedSent = true, rawTimeMs = null)
        assertFalse(CoinDowngradeGuard.shouldTripOnSettlement(downgradedHits = 0, expected = expected, settled = normalCoin))
    }
}
