package com.mangi.taotaosign.task

import com.mangi.taotaosign.ui.D11ProgressList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectedJumpTaskTest {

    private fun taskJson(
        id: String = "90023",
        taskType: String = "task_jump",
        actionType: String = "SWITCH",
        action: String = "ksnebula://home?token=abc",
        title: String = "去快手极速版领金币",
        assetsMode: String = "JUMP",
        androidAppName: String = "",
        times: Int = 0,
        maxTimes: Int = 1
    ): String {
        val extraJson = if (androidAppName.isNotBlank()) ""","extra":{"androidAppName":"$androidAppName"}""" else ""
        return """{
            "id":"$id",
            "taskType":"$taskType",
            "assetsMode":"$assetsMode",
            "assets":{"title":"$title","actionType":"$actionType","action":"$action"$extraJson},
            "taskParams":{"deliveryId":"$id"},
            "progress":{"times":$times,"maxTimes":$maxTimes}
        }""".trimIndent()
    }

    @Test
    fun acceptsJumpOpenAndExternalSchemeTasks() {
        val jumpDesc = SelectedActivityTask.describeJump(taskJson(taskType = "task_jump"))
        assertNotNull(jumpDesc)
        assertEquals("90023", jumpDesc?.id)

        val openDesc = SelectedActivityTask.describeJump(
            taskJson(id = "90024", taskType = "system_task_open", actionType = "VISIT", action = "alipays://home", title = "逛支付宝会员")
        )
        assertNotNull(openDesc)

        val appExtraDesc = SelectedActivityTask.describeJump(
            taskJson(id = "90025", taskType = "task_browse", actionType = "VISIT", action = "https://landing.test", title = "去菜鸟裹裹", androidAppName = "菜鸟")
        )
        assertNotNull(appExtraDesc)
    }

    @Test
    fun rejectsSignTradeExchangeShareAndGameTasks() {
        assertNull(SelectedActivityTask.describeJump(taskJson(taskType = "system_task_sign", action = "alipays://x", title = "每日签到")))
        assertNull(SelectedActivityTask.describeJump(taskJson(assetsMode = "PURCHASE", action = "alipays://x", title = "下单领金币")))
        assertNull(SelectedActivityTask.describeJump(taskJson(taskType = "task_exchange", action = "alipays://x", title = "积分换能量")))
        assertNull(SelectedActivityTask.describeJump(taskJson(action = "https://example.test/share", title = "分享给好友助力")))
        assertNull(SelectedActivityTask.describeJump(taskJson(taskType = "system_task_customize", actionType = "GAME", title = "玩一玩小游戏")))
        assertNull(SelectedActivityTask.describeJump(taskJson(times = 1, maxTimes = 1)))
    }

    @Test
    fun d11ProgressListRecognizesFakeJumpEntryAsRunnable() {
        val row = D11ProgressList.parse("任务[去快手极速版] 进度 0/1 | 入口=11111111-1111-1111-1111-111111111111 | ID=90023 | 类型=虚假跳转").single()
        assertEquals("虚假跳转", row.entryType)
        assertTrue(D11ProgressList.canRun(row))
        assertNotNull(D11ProgressList.entry(row))

        val completedRow = D11ProgressList.parse("任务[去快手极速版] 进度 1/1 | 入口=11111111-1111-1111-1111-111111111111 | ID=90023 | 类型=虚假跳转").single()
        assertFalse(D11ProgressList.canRun(completedRow))
    }
}
