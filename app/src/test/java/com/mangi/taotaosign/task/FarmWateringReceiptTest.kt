package com.mangi.taotaosign.task

import org.junit.Assert.assertEquals
import org.junit.Test

class FarmWateringReceiptTest {
    @Test
    fun classifiesWateringSuccessReadyToHarvestLimitsAndEmptyPayloads() {
        val successWithPayload = """{"api":"mtop.tmall.farm.orchard.plant.watering","data":{"canExchange":"false","currentProgress":"800"},"ret":["SUCCESS::调用成功"]}"""
        assertEquals(FarmTask.WateringReceipt.CONFIRMED, FarmTask.classifyWateringResponse(successWithPayload))

        val readyToHarvest = """{"api":"mtop.tmall.farm.orchard.plant.watering","data":{"canExchange":"true","currentProgress":"10000"},"ret":["SUCCESS::调用成功"]}"""
        assertEquals(FarmTask.WateringReceipt.READY_TO_HARVEST, FarmTask.classifyWateringResponse(readyToHarvest))

        val noFertilizer = """{"api":"mtop.tmall.farm.orchard.plant.watering","data":{"errorCode":"FERTILIZER_NOT_ENOUGH"},"ret":["SUCCESS::调用成功"]}"""
        assertEquals(FarmTask.WateringReceipt.LIMIT_OR_EMPTY, FarmTask.classifyWateringResponse(noFertilizer))

        val emptyData = """{"api":"mtop.tmall.farm.orchard.plant.watering","data":{},"ret":["SUCCESS::调用成功"]}"""
        assertEquals(FarmTask.WateringReceipt.UNCONFIRMED, FarmTask.classifyWateringResponse(emptyData))

        val explicitFailure = """{"api":"mtop.tmall.farm.orchard.plant.watering","data":{"canExchange":"false","isSuccess":false},"ret":["SUCCESS::调用成功"]}"""
        assertEquals(FarmTask.WateringReceipt.UNCONFIRMED, FarmTask.classifyWateringResponse(explicitFailure))
    }
}
