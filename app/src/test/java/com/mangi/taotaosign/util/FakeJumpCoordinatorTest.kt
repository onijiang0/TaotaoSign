package com.mangi.taotaosign.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeJumpCoordinatorTest {

    @Before
    fun setUp() {
        FakeJumpCoordinator.resetForTest()
    }

    @After
    fun tearDown() {
        FakeJumpCoordinator.resetForTest()
    }

    @Test
    fun unarmedCallsNeverIntercept() {
        assertFalse(FakeJumpCoordinator.shouldIntercept(null, "alipays://test"))
        assertFalse(FakeJumpCoordinator.shouldIntercept("random", "alipays://test"))
    }

    @Test
    fun armedTokenInterceptsAndRecordsReceipt() {
        val uri = "ksnebula://home"
        val token = FakeJumpCoordinator.arm(uri, nowMs = 1_000L, ttlMs = 3_000L)

        assertTrue(FakeJumpCoordinator.shouldIntercept(token, uri, nowMs = 1_500L))
        assertTrue(FakeJumpCoordinator.wasIntercepted(token))
    }

    @Test
    fun sameThreadSuppressionInterceptsEvenWhenIntentExtraStripped() {
        val uri = "alipays://platformapi/startapp"
        val token = FakeJumpCoordinator.arm(uri, nowMs = 1_000L, ttlMs = 3_000L)

        assertTrue(FakeJumpCoordinator.shouldIntercept(null, "https://rewritten", nowMs = 1_500L))
        FakeJumpCoordinator.disarm(token)
        assertFalse(FakeJumpCoordinator.shouldIntercept(null, "https://rewritten", nowMs = 1_600L))
    }

    @Test
    fun differentThreadWithoutTokenNeverIntercepts() {
        val uri = "cainiao://home"
        FakeJumpCoordinator.arm(uri, threadId = 100L, nowMs = 1_000L, ttlMs = 3_000L)

        assertFalse(FakeJumpCoordinator.shouldIntercept(null, uri, currentThreadId = 200L, nowMs = 1_500L))
    }

    @Test
    fun expiredTokenNeverIntercepts() {
        val uri = "fleamarket://home"
        val token = FakeJumpCoordinator.arm(uri, nowMs = 1_000L, ttlMs = 500L)

        assertFalse(FakeJumpCoordinator.shouldIntercept(token, uri, nowMs = 2_000L))
        assertFalse(FakeJumpCoordinator.wasIntercepted(token))
    }

    @Test
    fun dispatchableExternalSchemeClassification() {
        val accepted = listOf(
            "alipays://platformapi/startapp",
            "ksnebula://home",
            "cainiao://home",
            "fleamarket://home",
            "taobaolite://home",
            "sinaweibo://home",
            "baiduboxapp://home",
            "imeituan://home",
            "snssdk143://home"
        )
        accepted.forEach { uri ->
            assertTrue("Expected accepted external scheme: $uri", FakeJumpCoordinator.isDispatchableExternalScheme(uri))
        }

        val rejected = listOf(
            "http://example.com",
            "https://example.com",
            "tbopen://m.taobao.com",
            "taobao://m.taobao.com",
            "tmall://page.tm",
            "intent://scan/#Intent",
            "javascript:alert(1)",
            "",
            "not-a-uri"
        )
        rejected.forEach { uri ->
            assertFalse("Expected rejected scheme: $uri", FakeJumpCoordinator.isDispatchableExternalScheme(uri))
        }
    }

    @Test
    fun describeTargetSanitizesQueryParameters() {
        val described = FakeJumpCoordinator.describeTarget("ksnebula://task?token=secret123", "")
        assertEquals("ksnebula://", described)
        assertFalse(described.contains("secret123"))

        assertEquals("网页落地页", FakeJumpCoordinator.describeTarget("https://example.com?token=abc", ""))
        assertEquals("网页落地页", FakeJumpCoordinator.describeTarget("", "https://landing.example.com?a=1"))
        assertEquals("跳转目标", FakeJumpCoordinator.describeTarget("", ""))
    }
}
