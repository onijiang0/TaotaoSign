package com.mangi.taotaosign.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardReceiptExtractorTest {

    @Test
    fun `extractSettledFromResponse returns finalCount when errorCode is SENT`() {
        val resp = """
            {
              "data": {
                "errorCode": "success",
                "model": {
                  "id": "79084",
                  "rewards": [
                    {
                      "errorCode": "SENT",
                      "success": "true",
                      "win": "true",
                      "time": "1796819284136",
                      "result": {
                        "baseCount": "30",
                        "finalCount": "30",
                        "displayMaxCount": "30",
                        "unit": "淘金币",
                        "type": "coin"
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val settled = RewardReceiptExtractor.extractSettledFromResponse(resp, "79084")
        assertNotNull(settled)
        assertEquals("30", settled!!.amount)
        assertEquals(30L, settled.numericAmount)
        assertEquals("淘金币", settled.unit)
        assertTrue(settled.isConfirmedSent)
        assertEquals("实际到账 +30 淘金币", RewardReceiptExtractor.formatSettlementTail(settled, null))
    }

    @Test
    fun `extractSettledFromResponse highlights downgraded actual 1 coin vs expected 30`() {
        val resp = """
            {
              "data": {
                "errorCode": "success",
                "model": {
                  "id": "79084",
                  "rewards": [
                    {
                      "errorCode": "SENT",
                      "success": "true",
                      "win": "true",
                      "time": "1796819284136",
                      "result": {
                        "baseCount": "1",
                        "finalCount": "1",
                        "displayFinalCount": "1",
                        "displayMaxCount": "30",
                        "unit": "淘金币",
                        "type": "coin"
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val expected = RewardReceiptExtractor.ConfiguredReward("30", 30L, "淘金币")
        val settled = RewardReceiptExtractor.extractSettledFromResponse(resp, "79084")
        assertNotNull(settled)
        assertEquals("1", settled!!.amount)
        assertEquals(
            "实际到账 +1 淘金币（面板标注 30 淘金币）",
            RewardReceiptExtractor.formatSettlementTail(settled, expected)
        )
    }

    @Test
    fun `extractSettledFromResponse ignores pre-settlement static reward without SENT or win`() {
        val resp = """
            {
              "data": {
                "errorCode": "success",
                "model": {
                  "id": "79084",
                  "rewards": [
                    {
                      "expired": "false",
                      "result": {
                        "displayMaxCount": "30",
                        "maxCount": "30",
                        "baseCount": "30",
                        "unit": "淘金币"
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val settled = RewardReceiptExtractor.extractSettledFromResponse(resp, "79084")
        assertNull(settled)
        assertEquals(
            "响应未返回具体到账数，实际入账请以淘宝明细为准",
            RewardReceiptExtractor.formatSettlementTail(settled, null)
        )
    }

    @Test
    fun `extractSettledFromResponse ignores stale queryItem reward older than minTimeMs`() {
        val resp = """
            {
              "data": {
                "model": {
                  "id": "79084",
                  "rewards": [
                    {
                      "errorCode": "SENT",
                      "success": "true",
                      "win": "true",
                      "time": "1000000",
                      "result": {
                        "finalCount": "30",
                        "unit": "淘金币"
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        assertNull(RewardReceiptExtractor.extractSettledFromResponse(resp, "79084", "淘金币", minTimeMs = 1020000L))
        assertNotNull(RewardReceiptExtractor.extractSettledFromResponse(resp, "79084", "淘金币", minTimeMs = 1004000L))
    }

    @Test
    fun `extractSignReward reads coinBallNum or rewardAmount`() {
        val resp = """{"ret":["SUCCESS::调用成功"],"data":{"coinBallNum":"15","collectSuccess":"true"}}"""
        val settled = RewardReceiptExtractor.extractSignReward(resp)
        assertNotNull(settled)
        assertEquals("15", settled!!.amount)
        assertEquals(15L, settled.numericAmount)
        assertEquals("淘金币", settled.unit)
    }

    @Test
    fun `extractSettledFromResponse handles Farm fertilizer unit`() {
        val resp = """
            {
              "data": {
                "model": {
                  "id": "93729",
                  "rewards": [
                    {
                      "errorCode": "SENT",
                      "result": {
                        "finalCount": "1500",
                        "unit": "肥料",
                        "type": "fertilizer"
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val settled = RewardReceiptExtractor.extractSettledFromResponse(resp, "93729", "肥料")
        assertNotNull(settled)
        assertEquals("1500", settled!!.amount)
        assertEquals("肥料", settled.unit)
        assertEquals("实际到账 +1500 肥料", RewardReceiptExtractor.formatSettlementTail(settled, null))
    }
}
