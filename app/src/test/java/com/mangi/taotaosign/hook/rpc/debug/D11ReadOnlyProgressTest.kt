package com.mangi.taotaosign.hook.rpc.debug

import org.junit.Assert.*
import org.junit.Test

class D11ReadOnlyProgressTest {
    @Test fun capturedDeliveryIdIsIncludedAndMissingOrUnsafeIdsAreUnknown() {
        val raw = """{"ret":["SUCCESS::ok"],"data":{"model":[{"assets":{"title":"改名任务"},"progress":{"times":0,"maxTimes":10},"taskParams":{"deliveryId":"123456"}},{"assets":{"title":"无ID"},"progress":{"times":1,"maxTimes":2}},{"assets":{"title":"无效ID"},"taskParams":{"deliveryId":"secret-token"}}]}}"""
        val result = summarize(raw)
        assertTrue(result.contains("任务[改名任务] 进度 0/10 | ID=123456"))
        assertTrue(result.contains("任务[无ID] 进度 1/2 | ID=未知"))
        assertFalse(result.contains("secret-token"))
    }
    private fun summarize(raw: String): String {
        val cls = try { Class.forName("com.mangi.taotaosign.hook.rpc.debug.D11ReadOnlyProgress") } catch (_: ClassNotFoundException) { null }
        assertNotNull("只读进度解析器应存在", cls)
        val instance = cls!!.getField("INSTANCE").get(null)
        return (cls.getMethod("summarize", String::class.java).invoke(instance, raw) as List<*>).joinToString("\n")
    }

    @Test fun reportsProgressAndTiersWithoutCredentials() {
        val result = summarize("""{"ret":["SUCCESS::调用成功"],"data":{"model":[{"assets":{"title":"浏览会场"},"progress":{"times":2,"maxTimes":10},"taskParams":{"fromToken":"secret-token"}},{"assets":{"title":"累计奖励"},"progress":{"times":2},"subList":[{"awardThreshold":10,"status":"RECEIVED"},{"awardThreshold":20,"status":"CURRENT_COMPLETE"},{"awardThreshold":50}]}]}}""")
        assertTrue(result.contains("浏览会场") && result.contains("2/10"))
        assertTrue(result.contains("累计奖励") && result.contains("10") && result.contains("20") && result.contains("50"))
        assertTrue(result.contains("RECEIVED") && result.contains("CURRENT_COMPLETE"))
        assertFalse(result.contains("secret-token"))
    }

    @Test fun distinguishesMissingResponseErrorAndEmptyList() {
        assertTrue(summarize("null").contains("空响应"))
        assertTrue(summarize("""{"ret":["FAIL_SYS::error"]}""").contains("接口报错"))
        assertTrue(summarize("""{"ret":["SUCCESS::ok"],"data":{"model":[]}}""").contains("列表为空"))
        assertTrue(summarize("""{"ret":["SUCCESS::ok"],"data":{}}""").contains("缺少任务列表"))
    }
}
