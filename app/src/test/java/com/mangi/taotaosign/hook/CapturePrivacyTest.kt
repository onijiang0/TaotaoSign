package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class CapturePrivacyTest {
    private fun sanitize(value: String): String {
        val klass = Class.forName("com.mangi.taotaosign.hook.CapturePrivacy")
        val instance = klass.getField("INSTANCE").get(null)
        return klass.getMethod("sanitize", String::class.java).invoke(instance, value) as String
    }

    @Test fun nestedJsonAndUrlCredentialsAreNeverLogged() {
        val raw = """{"sceneId":"2141","asac":"private-asac","nested":"{\"fromToken\":\"private-token\"}","url":"https://example.com/path?sceneId=2141&token=private-url"}"""
        val result = sanitize(raw)
        assertFalse(result.contains("private-asac"))
        assertFalse(result.contains("private-token"))
        assertFalse(result.contains("private-url"))
        assertTrue(result.contains("2141"))
    }

    @Test fun malformedDataFailsClosed() {
        assertFalse(sanitize("not-json private-secret").contains("private-secret"))
    }

    @Test fun urlUserInfoAndFragmentsAreNotLogged() {
        val result = sanitize("https://person:private-password@example.com/path?sceneId=2141#private-fragment")
        assertFalse(result.contains("person"))
        assertFalse(result.contains("private-password"))
        assertFalse(result.contains("private-fragment"))
        assertTrue(result.contains("sceneId=2141"))
    }

    @Test fun commonIdentifiersAndUrlPathAreRedacted() {
        val raw = """{"email":"alice@example.com","sid":"private-session","accessKey":"private-key","info":"contact alice@example.com 13800138000","url":"https://example.com/private-path-secret?unknownKey=private-query"}"""
        val result = sanitize(raw)
        listOf("alice@example.com", "private-session", "private-key", "13800138000", "private-path-secret", "private-query").forEach {
            assertFalse("Leaked: $it", result.contains(it))
        }
    }

    @Test fun longNonSensitivePayloadIsNotTruncated() {
        val text = "x".repeat(500) + "tail-marker"
        assertTrue(sanitize("""{"description":"$text"}""").contains("tail-marker"))
    }

    @Test fun taskIdentifiersInJumpUrlsStayReadable() {
        val result = sanitize("https://pages.tmall.com/wow/z/tmtjb/tjbSSR/taocoin-pk?deliveryId=107312&sceneId=8912&activityId=100260&asac=private-asac")
        assertTrue("deliveryId 应保留", result.contains("deliveryId=107312"))
        assertTrue("sceneId 应保留", result.contains("sceneId=8912"))
        assertTrue("activityId 应保留", result.contains("activityId=100260"))
        assertFalse("凭证不得泄露", result.contains("private-asac"))
        assertFalse("路径不得泄露", result.contains("taocoin-pk"))
    }

    @Test fun overlongValueUnderSafeKeyIsStillRedacted() {
        // 白名单键放行取值，但仍限制长度，避免整段报文被塞进查询串。
        val long = "a".repeat(600)
        val result = sanitize("https://example.com/a?deliveryId=$long")
        assertFalse("超长值仍应打码", result.contains("aaaaaaaaaa"))
    }

    @Test fun sessionFingerprintsAreNeverLogged() {
        // cloudSailSid 与 hd_sid 实际是同一个会话 ID；shortTfs 是会话指纹。
        val raw = """{"cloudSailSid":"private-cs","hd_sid":"private-hd","shortTfs":"private-tfs"}"""
        val result = sanitize(raw)
        listOf("private-cs", "private-hd", "private-tfs").forEach {
            assertFalse("Leaked: $it", result.contains(it))
        }
    }

    @Test fun taskIdentifierKeysPassThroughEvenWhenValueLooksSensitive() {
        // 全部放行：任务标识类键的取值原样保留，即使值本身包含数字/字母混合。
        val result = sanitize("https://pages.tmall.com/x?originQueryId=AbC123xyz&coinSecurityDeliveryId=89139&orderSceneId=7980&entrancePosition=feedsOrder")
        listOf("originQueryId=AbC123xyz", "coinSecurityDeliveryId=89139", "orderSceneId=7980", "entrancePosition=feedsOrder").forEach {
            assertTrue("应保留: $it", result.contains(it))
        }
    }

    @Test fun displayKeysPassThroughInJson() {
        val raw = """{"disableNav":"YES","x-ssr":"true","prismChannel":"poplayer","largescreenstyle":"fullscreen"}"""
        val result = sanitize(raw)
        listOf("YES", "true", "poplayer", "fullscreen").forEach {
            assertTrue("应保留: $it", result.contains(it))
        }
    }

    @Test fun testModeIsOffByDefault() {
        val klass = Class.forName("com.mangi.taotaosign.hook.CapturePrivacy")
        val instance = klass.getField("INSTANCE").get(null)
        val raw = """{"asac":"private-asac"}"""
        val result = klass.getMethod("sanitize", String::class.java).invoke(instance, raw) as String
        assertFalse("默认必须脱敏", result.contains("private-asac"))
    }

    @Test fun testModeBypassesMaskingWhenEnabled() {
        val klass = Class.forName("com.mangi.taotaosign.hook.CapturePrivacy")
        val instance = klass.getField("INSTANCE").get(null)
        val setter = klass.getMethod("setBypassProvider", kotlin.jvm.functions.Function0::class.java)
        try {
            setter.invoke(instance, { true })
            val raw = """{"asac":"private-asac"}"""
            assertEquals("开启测试模式后应写原始值", raw, klass.getMethod("sanitize", String::class.java).invoke(instance, raw))
        } finally {
            setter.invoke(instance, { false })
        }
    }
}
