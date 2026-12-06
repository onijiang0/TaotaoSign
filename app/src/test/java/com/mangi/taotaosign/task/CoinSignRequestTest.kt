package com.mangi.taotaosign.task

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class CoinSignRequestTest {
    @Test fun signRequestMatchesCapturedSignRewardSenderPayload() {
        val raw = CoinTask.buildSignRequestData("test-asac-value")
        val root = Json.parseToJsonElement(raw).jsonObject
        assertEquals("taoCoin", root["bizCode"]?.jsonPrimitive?.content)
        assertEquals("coinTown", root["subBizCode"]?.jsonPrimitive?.content)
        assertEquals("signRewardSender", root["source"]?.jsonPrimitive?.content)
        assertEquals("signPage", root["page"]?.jsonPrimitive?.content)
        assertEquals("test-asac-value", root["asac"]?.jsonPrimitive?.content)
        assertEquals("{}", root["extraParams"]?.jsonPrimitive?.content)

        val params = Json.parseToJsonElement(root["params"]!!.jsonPrimitive.content).jsonObject
        assertEquals("homepage", params["miniappSourceChannel"]?.jsonPrimitive?.content)
        assertEquals("home", params["uniapp_page"]?.jsonPrimitive?.content)
        assertEquals("true", params["pha_h5"]?.jsonPrimitive?.content)
        assertEquals("868102834", params["aio_x_id"]?.jsonPrimitive?.content)
        assertEquals("true", params["x-ssr"]?.jsonPrimitive?.content)
        assertEquals("wua", params["x-sec"]?.jsonPrimitive?.content)
        assertEquals("a2141.1.iconsv5.3", params["spm"]?.jsonPrimitive?.content)
        assertEquals("1011525", params["uniapp_id"]?.jsonPrimitive?.content)
        assertEquals("true", params["pha_nav"]?.jsonPrimitive?.content)
        assertEquals("test-asac-value", params["asac"]?.jsonPrimitive?.content)
        assertEquals("YES", params["disableNav"]?.jsonPrimitive?.content)
        assertEquals("tbHome", params["hd_from"]?.jsonPrimitive?.content)
        assertEquals("1007.home_icon.lingjb.d", params["scm"]?.jsonPrimitive?.content)
    }

    @Test fun classifiesCoinBallNumSuccessEmptyDataAndRepeatResponses() {
        val v3Success = """{"api":"mtop.coingame.collect.reward","data":{"coinBallNum":"1","extraData":{"coin":"15"}},"ret":["SUCCESS::调用成功"],"v":"3.0"}"""
        assertEquals(CoinTask.SignReceipt.CONFIRMED, CoinTask.classifySignResponse(v3Success))

        val emptyData = """{"api":"mtop.coingame.collect.reward","data":{},"ret":["SUCCESS::调用成功"],"v":"3.0"}"""
        assertEquals(CoinTask.SignReceipt.GATEWAY_EMPTY_DATA, CoinTask.classifySignResponse(emptyData))

        val repeat = """{"api":"mtop.coingame.collect.reward","data":{"errorCode":"repeat_sign"},"ret":["SUCCESS::调用成功"],"v":"3.0"}"""
        assertEquals(CoinTask.SignReceipt.REPEAT, CoinTask.classifySignResponse(repeat))

        val bizFailure = """{"api":"mtop.coingame.collect.reward","data":{"coinBallNum":"1","isSuccess":false},"ret":["SUCCESS::调用成功"],"v":"3.0"}"""
        assertEquals(CoinTask.SignReceipt.UNCONFIRMED, CoinTask.classifySignResponse(bizFailure))
    }
}
