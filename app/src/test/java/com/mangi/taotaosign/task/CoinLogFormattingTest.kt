package com.mangi.taotaosign.task

import org.junit.Assert.assertEquals
import org.junit.Test

class CoinLogFormattingTest {

    @Test
    fun browseRunKeyUsesServerTimesPlusOffset() {
        assertEquals("coin::browse::79147::1", CoinLogFormatting.browseRunKey("79147", baseTimes = 1, offset = 0))
        assertEquals("coin::browse::79147::2", CoinLogFormatting.browseRunKey("79147", baseTimes = 1, offset = 1))
        assertEquals("coin::browse::79147::0", CoinLogFormatting.browseRunKey("79147", baseTimes = 0, offset = 0))
    }

    @Test
    fun pendingRoundIndexClampsWithinSupportedBounds() {
        assertEquals(1, CoinLogFormatting.pendingRoundIndex(baseTimes = 1, offset = 0))
        assertEquals(2, CoinLogFormatting.pendingRoundIndex(baseTimes = 1, offset = 1))
        assertEquals(2, CoinLogFormatting.pendingRoundIndex(baseTimes = 3, offset = 1))
        assertEquals(0, CoinLogFormatting.pendingRoundIndex(baseTimes = -1, offset = 0))
    }

    @Test
    fun formatsBonusClaimedLinesConcisely() {
        assertEquals("第一档（30淘金币），已领取（跳过）", CoinLogFormatting.formatBonusClaimedLine("1", "30"))
        assertEquals("第二档（50淘金币），已领取（跳过）", CoinLogFormatting.formatBonusClaimedLine("2", "50"))
        assertEquals("第三档（100淘金币），已领取（跳过）", CoinLogFormatting.formatBonusClaimedLine("3", "100"))
        assertEquals("第6档（奖励），已领取（跳过）", CoinLogFormatting.formatBonusClaimedLine("6", ""))
    }
}
