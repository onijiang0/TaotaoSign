package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

class SelectedActivityTaskTest {
    @Test fun unavailableTasksExplainWhyWithoutExposingActionOrCredentials() {
        val jump = item("90023", type = "task_jump").replace("\"actionType\":\"VISIT\"", "\"actionType\":\"ACTION_ND\"")
        assertEquals("跳转链路尚未确认；可开启全量抓取并手动完成一次，供分析接入", SelectedActivityTask.unavailableReason(jump))
        assertEquals("任务已完成或进度不可用，请刷新列表", SelectedActivityTask.unavailableReason(item("123").replace("\"times\":0", "\"times\":10")))
        assertEquals("签到或奖励任务不在浏览单项入口中", SelectedActivityTask.unavailableReason(item("123", type = "system_task_sign")))
        assertEquals("任务信息不完整，请刷新列表", SelectedActivityTask.unavailableReason("{}"))
    }
    private fun item(id: String, type: String = "task_browse", mode: String = "VISIT", title: String = "浏览活动") =
        """{"id":"$id","taskType":"$type","assetsMode":"$mode","assets":{"title":"$title","actionType":"VISIT","action":"https://example.test/a?sceneId=2141"},"taskParams":{"deliveryId":"$id"},"progress":{"times":0,"maxTimes":10}}"""

    @Test fun selectionUsesTheCapturedIdAndRejectsAmbiguousTasks() {
        val selected = item("123")
        val token = SelectedActivityTask.describe(selected)!!
        assertEquals("123", token.id)
        assertNotNull(SelectedActivityTask.select(listOf(item("456"), selected), token))
        assertNull(SelectedActivityTask.select(listOf(selected, selected), token))
        assertNull(SelectedActivityTask.select(listOf(selected, item("123", type = "system_task_sign")), token))
        assertNull(SelectedActivityTask.select(listOf(item("456")), token))
    }

    @Test fun changedTargetOrUnavailableProgressCannotBeSelected() {
        val selected = item("123")
        val token = SelectedActivityTask.describe(selected)!!
        assertNull(SelectedActivityTask.select(listOf(selected.replace("sceneId=2141", "sceneId=5387")), token))
        assertNull(SelectedActivityTask.select(listOf(selected.replace("\"id\":\"123\"", "\"id\":\"456\"")), token))
        assertNull(SelectedActivityTask.describe(selected.replace("\"times\":0", "\"times\":10")))
        assertNull(SelectedActivityTask.describe(selected.replace("\"times\":0,", "")))
        assertNull(SelectedActivityTask.describe(selected.replace("\"progress\":{", "\"complete\":true,\"progress\":{")))
        assertNull(SelectedActivityTask.describe(selected.replace("\"progress\":{", "\"progress\":{\"status\":\"COMPLETE\",")))
        assertNull(SelectedActivityTask.describe(selected.replace("\"progress\":{", "\"status\":\"CAN_AWARD\",\"progress\":{")))
    }

    @Test fun coinCapabilityCannotBeConsumedAsFarm() {
        val coin = ActivitySnapshotStore.coin
        val farm = ActivitySnapshotStore.farm
        coin.clear(); farm.clear()
        val token = coin.issueFlexible("a", 1, "browse", "123", "fingerprint", 1000)
        assertNull(farm.consumeFlexible(token, "a", 1, 1001))
        assertEquals("123", coin.consumeFlexible(token, "a", 1, 1001)?.id)
    }

    @Test fun signingAwardsAndPurchasesDoNotBecomeBrowseEntries() {
        assertNull(SelectedActivityTask.describe(item("123", type = "system_task_sign")))
        assertNull(SelectedActivityTask.describe(item("123", type = "system_task_process_new")))
        assertNull(SelectedActivityTask.describe(item("123", mode = "PURCHASE")))
        assertNull(SelectedActivityTask.describe(item("123", title = "签到领礼包")))
        assertNull(SelectedActivityTask.describe(item("")))
    }

    @Test fun executionDispatchesOnlySelectedTaskAndStopsIfAccountChanges() = runBlocking {
        val target = item("123")
        val selected = SelectedActivityTask.describe(target)!!
        val executed = mutableListOf<String>()
        val ok = SelectedActivityTask.execute(selected, {
            listOf(item("456"), item("777", type = "system_task_sign"), item("888", type = "system_task_process_new"), target)
        }, { true }) { executed.add(it) }
        assertTrue(ok)
        assertEquals(listOf(target), executed)
        val stopped = SelectedActivityTask.execute(selected, { listOf(target) }, { false }) { executed.add(it) }
        assertFalse(stopped)
        assertEquals(listOf(target), executed)
        var checks = 0
        val switched = SelectedActivityTask.execute(selected, { listOf(target) }, { checks++ == 0 }) { executed.add(it) }
        assertFalse(switched)
        assertEquals(listOf(target), executed)
    }
}
