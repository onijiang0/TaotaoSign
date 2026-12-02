package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class D11SnapshotFieldDiffTest {
    private fun item(action: String, type: String = "task_browse", mode: String = "VISIT", actionType: String = "VISIT") =
        """{"taskParams":{"deliveryId":"123","taskType":"$type"},"assetsMode":"$mode","assets":{"title":"浏览","actionType":"$actionType","action":"$action"}}"""

    private fun explain(fingerprint: String, raw: String): String {
        val cls = Class.forName("com.mangi.taotaosign.task.D11SnapshotFieldDiff")
        val method = cls.declaredMethods.first { it.name == "explain" }
        method.isAccessible = true
        return method.invoke(cls.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null), fingerprint, raw) as String
    }

    @Test fun reportsChangedFieldsAndSafeKeysWithoutValuesOrSecretNames() {
        val old = item("https://old.example/page?sceneId=1&secretKey=privateA#one")
        val current = item("https://new.example/page?sceneId=2&secretKey=privateB#two", mode = "REMOTE")
        val result = explain(D11TaskIdentity.fingerprint(old)!!, current)
        assertTrue(result.contains("mode"))
        assertTrue(result.contains("action_base"))
        assertTrue(result.contains("fragment"))
        assertTrue(result.contains("sceneid"))
        assertTrue(result.contains("unknown=1"))
        listOf("privateA", "privateB", "secretKey", "old.example", "new.example").forEach { assertFalse(result.contains(it)) }
    }

    @Test fun invalidCurrentAndUnavailableBaselineAreReportedWithoutRawInput() {
        val fp = D11TaskIdentity.fingerprint(item("https://example.test/page?sceneId=1"))!!
        assertTrue(explain(fp, "secret raw response").contains("unavailable"))
        assertTrue(explain("unknown", item("https://example.test/page")).contains("unavailable"))
    }

    @Test fun namesOfOrdinaryUnknownParametersAreShownButCredentialsAndValuesAreNot() {
        val old = item("https://example.test/page?disableNav=no&forceThemis=0&sessionToken=privateA&cloudSailSid=sidA&wua=longA")
        val current = item("https://example.test/page?disableNav=yes&forceThemis=1&sessionToken=privateB&cloudSailSid=sidB&wua=longB")
        val result = explain(D11TaskIdentity.fingerprint(old)!!, current)
        assertTrue(result.contains("query:disablenav"))
        assertTrue(result.contains("query:forcethemis"))
        assertTrue(result.contains("unknown=3"))
        listOf("private", "sessiontoken", "cloudsailsid", "wua", "sidA", "longA").forEach { assertFalse(result.contains(it)) }
    }
}
