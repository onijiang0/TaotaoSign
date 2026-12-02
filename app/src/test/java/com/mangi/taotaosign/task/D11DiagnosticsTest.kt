package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class D11DiagnosticsTest {
    private fun response(value: String): String {
        val type = try { Class.forName("com.mangi.taotaosign.task.D11Diagnostics") } catch (_: ClassNotFoundException) { null }
        assertNotNull("D11 response diagnostics required", type)
        return type!!.getMethod("response", String::class.java).invoke(type.getField("INSTANCE").get(null), value) as String
    }

    @Test fun responseClassificationDoesNotExposeServerValues() {
        assertTrue(response("").contains("无响应"))
        assertTrue(response("null").contains("无响应"))
        assertTrue(response("not-json").contains("格式无效"))
        assertTrue(response("""{"ret":["FAIL::secret-value"]}""").contains("接口报错"))
        val business = response("""{"ret":["SUCCESS::ok"],"data":{"errorCode":"private-value"}}""")
        assertTrue(business.contains("业务报错"))
        assertFalse(business.contains("private-value"))
        assertTrue(response("""{"data":null}""").contains("数据为空"))
        assertTrue(response("""{"data":{"errorCode":"success"}}""").contains("成功"))
        assertTrue(response("""{"data":{}}""").contains("缺少业务状态"))
    }

    @Test fun credentialDescriptionReportsPresenceAndChangeWithoutValues() {
        val type = Class.forName("com.mangi.taotaosign.task.D11Diagnostics")
        val result = type.getMethod("credentials", String::class.java, String::class.java, String::class.java, String::class.java)
            .invoke(type.getField("INSTANCE").get(null), "old-secret", "", "new-secret", "token-secret") as String
        assertTrue(result.contains("已更新"))
        assertTrue(result.contains("存在"))
        assertFalse(result.contains("secret"))
    }
}
