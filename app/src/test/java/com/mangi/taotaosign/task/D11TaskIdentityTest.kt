package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class D11TaskIdentityTest {
    @Test fun verifiedJumpAllowsRenamedTitleButStillBindsDestination() {
        val raw = """{"taskType":"task_jump","assetsMode":"REMOTE","taskParams":{"deliveryId":"100340"},"assets":{"title":"好物沉浸看","actionType":"ACTION_ND","action":"https://kus.m.taobao.com/page?sceneId=8917"}}"""
        val original = D11TaskIdentity.fingerprint(raw)
        val method = D11TaskIdentity::class.java.declaredMethods.firstOrNull { it.name == "fingerprintVerified" }
        assertNotNull("verified snapshots need a revalidation path", method)
        method!!.isAccessible = true
        fun fingerprint(input: String) = method.invoke(D11TaskIdentity, input) as String?
        assertEquals(original, fingerprint(raw.replace("好物沉浸看", "看看#新商品")))
        assertNotEquals(original, fingerprint(raw.replace("sceneId=8917", "sceneId=8918")))
        assertNotEquals(original, fingerprint(raw.replace("/page?", "/other?")))
    }
    @Test fun verifiedD11JumpKeepsTargetBindingAndRejectsUnrelatedJump() {
        val raw = """{"taskType":"task_jump","assetsMode":"REMOTE","taskParams":{"deliveryId":"100340"},"assets":{"title":"好物沉浸看","actionType":"ACTION_ND","action":"https://kus.m.taobao.com/page?sceneId=8917"}}"""
        val identity = D11TaskIdentity.fingerprint(raw)
        assertNotNull(identity)
        assertNotEquals(identity, D11TaskIdentity.fingerprint(raw.replace("sceneId=8917", "sceneId=8918")))
        assertNull(D11TaskIdentity.fingerprint(raw.replace("好物沉浸看", "搜索商品")))
        assertNull(D11TaskIdentity.fingerprint(raw.replace("ACTION_ND", "SYSTEM_SWITCH")))
        assertNull(D11TaskIdentity.fingerprint(raw.replace("REMOTE", "PURCHASE")))
    }
    private fun task(id: String = "123", type: String = "task_browse", mode: String = "VISIT", action: String = "https://example.com/page?sceneId=8917&session=x") =
        """{"taskParams":{"deliveryId":"$id","taskType":"$type"},"assetsMode":"$mode","assets":{"title":"动态标题","actionType":"VISIT","action":"$action"}}"""

    @Test fun onlySafeBrowseTasksWithRealIdsHaveAnIdentity() {
        assertNotNull(D11TaskIdentity.fingerprint(task()))
        assertNull(D11TaskIdentity.fingerprint(task(id = "")))
        assertNull(D11TaskIdentity.fingerprint(task(type = "task_trade")))
        assertNull(D11TaskIdentity.fingerprint(task(mode = "PURCHASE")))
    }

    @Test fun changingTargetOrTypeIsNotTheSameTask() {
        val first = D11TaskIdentity.fingerprint(task())
        assertNotEquals(first, D11TaskIdentity.fingerprint(task(action = "https://example.com/page?sceneId=8917&session=y")))
        assertNotEquals(first, D11TaskIdentity.fingerprint(task(action = "https://example.com/other?sceneId=8917")))
        assertNotEquals(first, D11TaskIdentity.fingerprint(task(action = "https://example.com/page?sceneId=8918")))
        assertNotEquals(first, D11TaskIdentity.fingerprint(task(action = "https://example.com/page?sceneId=8917&session=x&unknownTarget=1")))
        assertNotEquals(first, D11TaskIdentity.fingerprint(task(id = "456")))
    }
}
