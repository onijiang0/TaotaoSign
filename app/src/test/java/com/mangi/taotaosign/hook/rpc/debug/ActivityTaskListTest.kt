package com.mangi.taotaosign.hook.rpc.debug

import org.junit.Assert.*
import org.junit.Test

class ActivityTaskListTest {
    @Test fun displaysCapturedDeliveryIdAndRealProgressWithoutCredentials() {
        val raw = """{"ret":["SUCCESS::ok"],"data":{"model":[{"id":"12","assets":{"title":"可改名"},"taskParams":{"deliveryId":"456","fromToken":"private-token"},"progress":{"times":0,"maxTimes":10}},{"assets":{"title":"缺少进度"},"taskParams":{}}]}}"""
        val result = ActivityTaskList.summarize(raw).joinToString("\n")
        assertTrue(result.contains("任务[可改名] 进度 0/10 | ID=456"))
        assertTrue(result.contains("任务[缺少进度] 进度 未知/未知 | ID=未知"))
        assertFalse(result.contains("private-token"))
    }

    @Test fun acceptsSingleObjectAndRejectsFailures() {
        val raw = """{"ret":["SUCCESS"],"data":{"model":{"id":"123","progress":{"times":1,"maxTimes":5}}}}"""
        assertTrue(ActivityTaskList.summarize(raw).joinToString().contains("1/5 | ID=123"))
        assertTrue(ActivityTaskList.summarize("""{"ret":["SUCCESS","FAIL::error"],"data":{"model":[]}}""").single().startsWith("查询失败"))
        assertTrue(ActivityTaskList.summarize("""{"ret":["SUCCESS"],"data":{"isSuccess":false,"model":[]}}""").single().startsWith("查询失败"))
        assertTrue(ActivityTaskList.summarize("""{"ret":["SUCCESS"],"data":{"model":[null]}}""").single().startsWith("查询失败"))
    }
}
