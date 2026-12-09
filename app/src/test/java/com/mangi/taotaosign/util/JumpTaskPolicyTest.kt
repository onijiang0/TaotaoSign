package com.mangi.taotaosign.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JumpTaskPolicyTest {

    @Test
    fun classifiesCapturedTasksAccurately() {
        assertEquals(
            JumpProtocol.WANGZHUAN_VIDEO,
            JumpTaskPolicy.classify(
                taskType = "task_jump",
                actionType = "VISIT",
                action = "https://h5.m.taobao.com/app/test?bizCode=wangzhuan&gameId=590&sceneSource=taojinbi2026",
                title = "逛逛短视频得金币"
            )
        )

        assertEquals(
            JumpProtocol.INSTANT_CLICK_JUMP,
            JumpTaskPolicy.classify(
                taskType = "task_jump",
                actionType = "VISIT",
                action = "https://s.click.taobao.com/t?e=m%3D2&prismTrace=79268",
                title = "去淘宝好物页看看"
            )
        )

        assertEquals(
            JumpProtocol.XIANYU_LANDING_JUMP,
            JumpTaskPolicy.classify(
                taskType = "task_browse",
                actionType = "VISIT",
                action = "https://market.m.taobao.com/app/idleFish-F2e/widle-taobao-rax/page-detail",
                title = "去闲鱼币领现金红包"
            )
        )
        assertEquals(
            JumpProtocol.XIANYU_LANDING_JUMP,
            JumpTaskPolicy.classify(
                taskType = "system_task_open",
                actionType = "SWITCH",
                action = "fleamarket://fish_coin_game?channel=taojinbi",
                title = "去领现金"
            )
        )

        assertEquals(
            JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP,
            JumpTaskPolicy.classify("task_jump", "SYSTEM_SWITCH", "taobaolite://m.ltao.com/open/index.html", "去淘宝特价版逛一逛")
        )
        assertEquals(
            JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP,
            JumpTaskPolicy.classify("task_jump", "SYSTEM_SWITCH", "sinaweibo://discover?lfid=1", "去微博看看热搜")
        )
        assertEquals(
            JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP,
            JumpTaskPolicy.classify("task_jump", "VISIT", "https://m.taobao.com/test?prismChannel=poplayer", "看精选会场")
        )

        val externalCases = listOf(
            listOf("task_jump", "SYSTEM_SWITCH", "alipays://platformapi/startapp?appId=20000067", "去金豆夺宝0元领盲盒", ""),
            listOf("task_open", "SYSTEM_SWITCH", "ksnebula://featured", "去快手极速版领福利", ""),
            listOf("system_task_open", "SYSTEM_SWITCH", "imeituan://www.meituan.com/msv/home", "去美团短视频领现金", ""),
            listOf("system_task_open", "SYSTEM_SWITCH", "snssdk143://daoliang", "去头条刷热点领现金", ""),
            listOf("system_task_open", "SYSTEM_SWITCH", "qtt://web", "去逛逛趣头条赚金币", ""),
            listOf("system_task_open", "SYSTEM_SWITCH", "cainiao://startapp/web", "去菜鸟裹酱每天领PS5", ""),
            listOf("task_open", "SYSTEM_SWITCH", "baiduboxapp://v1/easybrowse", "去百度App领现金", "com.baidu.searchbox"),
            listOf("system_task_open", "SYSTEM_SWITCH", "com.greenpoint://android.mc10086.activity", "去中国移动抽百元话费", ""),
            listOf("system_task_open", "SYSTEM_SWITCH", "dianping://picassobox", "去大众点评领现金红包", "")
        )
        externalCases.forEach { (type, actionType, action, title, appName) ->
            assertEquals(
                "Expected EXTERNAL_CALLBACK_SWITCH for $title ($action)",
                JumpProtocol.EXTERNAL_CALLBACK_SWITCH,
                JumpTaskPolicy.classify(type, actionType, action, title, appName)
            )
        }

        assertEquals(
            JumpProtocol.IMMERSIVE_BROWSE,
            JumpTaskPolicy.classify("system_task_browse", "VISIT", "https://pages.tmall.com/wow/z/tmt/coin", "淘金币趣味课堂")
        )
        assertEquals(
            JumpProtocol.IMMERSIVE_BROWSE,
            JumpTaskPolicy.classify("system_task_browse", "VISIT", "https://pages.tmall.com/test?prismChannel=poplayer", "逛88VIP会员甄选频道")
        )
        assertEquals(
            JumpProtocol.IMMERSIVE_BROWSE,
            JumpTaskPolicy.classify("system_task_browse", "VISIT", "https://pages.tmall.com/test?prismChannel=poplayer", "来淘宝闪购分百亿补贴")
        )
    }

    @Test
    fun executionModeDecisions() {
        // SMART_FAKE
        JumpProtocol.entries.forEach { proto ->
            assertFalse(JumpTaskPolicy.shouldSkip(proto, JumpExecutionMode.SMART_FAKE))
            assertTrue(JumpTaskPolicy.shouldUseFakeJump(proto, JumpExecutionMode.SMART_FAKE))
        }

        // FAKE_ONLY_SKIP_CALLBACK
        assertTrue(JumpTaskPolicy.shouldSkip(JumpProtocol.EXTERNAL_CALLBACK_SWITCH, JumpExecutionMode.FAKE_ONLY_SKIP_CALLBACK))
        assertFalse(JumpTaskPolicy.shouldSkip(JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP, JumpExecutionMode.FAKE_ONLY_SKIP_CALLBACK))
        assertFalse(JumpTaskPolicy.shouldSkip(JumpProtocol.XIANYU_LANDING_JUMP, JumpExecutionMode.FAKE_ONLY_SKIP_CALLBACK))
        assertTrue(JumpTaskPolicy.shouldUseFakeJump(JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP, JumpExecutionMode.FAKE_ONLY_SKIP_CALLBACK))

        // HYBRID_CALLBACK_REAL
        assertFalse(JumpTaskPolicy.shouldUseFakeJump(JumpProtocol.EXTERNAL_CALLBACK_SWITCH, JumpExecutionMode.HYBRID_CALLBACK_REAL))
        assertFalse(JumpTaskPolicy.shouldUseFakeJump(JumpProtocol.XIANYU_LANDING_JUMP, JumpExecutionMode.HYBRID_CALLBACK_REAL))
        assertTrue(JumpTaskPolicy.shouldUseFakeJump(JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP, JumpExecutionMode.HYBRID_CALLBACK_REAL))
        assertTrue(JumpTaskPolicy.shouldUseFakeJump(JumpProtocol.WANGZHUAN_VIDEO, JumpExecutionMode.HYBRID_CALLBACK_REAL))
        assertTrue(JumpTaskPolicy.shouldUseFakeJump(JumpProtocol.INSTANT_CLICK_JUMP, JumpExecutionMode.HYBRID_CALLBACK_REAL))

        // ALL_REAL
        assertFalse(JumpTaskPolicy.shouldUseFakeJump(JumpProtocol.EXTERNAL_CALLBACK_SWITCH, JumpExecutionMode.ALL_REAL))
        assertFalse(JumpTaskPolicy.shouldUseFakeJump(JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP, JumpExecutionMode.ALL_REAL))
        assertTrue(JumpTaskPolicy.shouldUseFakeJump(JumpProtocol.WANGZHUAN_VIDEO, JumpExecutionMode.ALL_REAL))
        assertTrue(JumpTaskPolicy.shouldUseFakeJump(JumpProtocol.INSTANT_CLICK_JUMP, JumpExecutionMode.ALL_REAL))
        assertFalse(JumpTaskPolicy.isDefaultFakeMode(JumpExecutionMode.ALL_REAL.code))
        assertTrue(JumpTaskPolicy.isDefaultFakeMode(JumpExecutionMode.SMART_FAKE.code))
    }

    @Test
    fun requiresStartTriggerOnlyForImmersiveBrowse() {
        assertTrue(JumpTaskPolicy.requiresStartTrigger(JumpProtocol.IMMERSIVE_BROWSE))
        assertFalse(JumpTaskPolicy.requiresStartTrigger(JumpProtocol.WANGZHUAN_VIDEO))
        assertFalse(JumpTaskPolicy.requiresStartTrigger(JumpProtocol.INSTANT_CLICK_JUMP))
        assertFalse(JumpTaskPolicy.requiresStartTrigger(JumpProtocol.XIANYU_LANDING_JUMP))
        assertFalse(JumpTaskPolicy.requiresStartTrigger(JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP))
        assertFalse(JumpTaskPolicy.requiresStartTrigger(JumpProtocol.EXTERNAL_CALLBACK_SWITCH))
    }

    @Test
    fun wangzhuanPayloadBuilderExtractsUrlAndTaskParams() {
        val actionUrl = "https://h5.m.taobao.com/guangguang?tabid=video&userToken=uTok99&sceneSource=taojinbi2026&bizCode=wangzhuan&gameId=590&sceneCode=cif"
        val fetchJson = JumpTaskPolicy.buildWangzhuanRequest(
            ability = "task-undertake-fetch",
            actionUrl = actionUrl,
            deliveryId = "108673",
            implId = "other_1437_3545005_108673_0",
            fromToken = "ftok_1",
            sceneId = "5365",
            activityId = "100089",
            originQueryId = "qid_123"
        )
        val root = Json.parseToJsonElement(fetchJson).jsonObject
        assertEquals("wangzhuan", root["bizType"]?.jsonPrimitive?.content)
        val models = Json.parseToJsonElement(root["models"]!!.jsonPrimitive.content).jsonArray
        val modelObj = models[0].jsonObject
        assertEquals("task-undertake-fetch", modelObj["ability"]?.jsonPrimitive?.content)
        val exParams = modelObj["exParams"]!!.jsonObject
        assertEquals("590", exParams["gameId"]?.jsonPrimitive?.content)
        assertEquals("uTok99", exParams["userToken"]?.jsonPrimitive?.content)
        val extra = exParams["undertakeExtraParams"]!!.jsonObject
        assertEquals("108673", extra["deliveryId"]?.jsonPrimitive?.content)
        assertEquals("other_1437_3545005_108673_0", extra["implId"]?.jsonPrimitive?.content)
        assertEquals("ftok_1", extra["fromToken"]?.jsonPrimitive?.content)
        assertEquals("5365", extra["sceneId"]?.jsonPrimitive?.content)
        assertEquals("100089", extra["hd_from_id"]?.jsonPrimitive?.content)

        val finishJson = JumpTaskPolicy.buildWangzhuanRequest(
            ability = "task-undertake-finish",
            actionUrl = actionUrl,
            deliveryId = "108673",
            implId = "other_1437_3545005_108673_0",
            fromToken = "ftok_1",
            sceneId = "5365",
            activityId = "100089",
            originQueryId = "qid_123"
        )
        val finishModels = Json.parseToJsonElement(
            Json.parseToJsonElement(finishJson).jsonObject["models"]!!.jsonPrimitive.content
        ).jsonArray
        assertEquals("task-undertake-finish", finishModels[0].jsonObject["ability"]?.jsonPrimitive?.content)
    }

    @Test
    fun xianyuActionRecordPayloadBuilder() {
        val payload = JumpTaskPolicy.buildXianyuActionRecord("fleamarket://fish_coin_game?channel=taojinbi", "taojinbi")
        val root = Json.parseToJsonElement(payload).jsonObject
        assertEquals("taojinbi", root["channel"]?.jsonPrimitive?.content)
        assertEquals("default_activity", root["callSource"]?.jsonPrimitive?.content)
        assertEquals("1", root["callType"]?.jsonPrimitive?.content)
        val ext = Json.parseToJsonElement(root["extJson"]!!.jsonPrimitive.content).jsonObject
        assertEquals("fleamarket://fish_coin_game?channel=taojinbi", ext["actUrl"]?.jsonPrimitive?.content)

        val fallback = JumpTaskPolicy.buildXianyuActionRecord("https://market.m.taobao.com/idle", "farm")
        val fallbackExt = Json.parseToJsonElement(
            Json.parseToJsonElement(fallback).jsonObject["extJson"]!!.jsonPrimitive.content
        ).jsonObject
        assertEquals("fleamarket://fish_coin_game?channel=farm", fallbackExt["actUrl"]?.jsonPrimitive?.content)
    }
}
