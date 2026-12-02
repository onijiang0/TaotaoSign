package com.mangi.taotaosign.task

import com.mangi.taotaosign.model.BaseModel
import com.mangi.taotaosign.util.Log
import kotlinx.coroutines.delay
import kotlin.random.Random

/** Runs inside the existing task coroutine; cancellation and the run lock remain owned by its caller. */
object TaskDelays {
    suspend fun waitBetween(category: Boolean, minimumMs: Long) {
        val preset = BaseModel.randomTaskDelayPreset.value ?: 1
        val customMin = BaseModel.randomTaskDelayMin.value ?: 10
        val customMax = BaseModel.randomTaskDelayMax.value ?: 40
        if (BaseModel.randomTaskDelay.value == true && preset == 3 &&
            (customMin !in 1..300 || customMax !in customMin..300)) {
            Log.record("TaskDelay", "自定义延迟范围无效，本次使用标准档；请调整最短和最长等待")
        }
        val duration = TaskDelayPolicy.choose(
            BaseModel.randomTaskDelay.value == true,
            preset, customMin, customMax,
            category, minimumMs, Random.Default
        )
        Log.record("TaskDelay", "等待${if (category) "任务分类切换" else "下一轮"}: ${(duration + 999) / 1000}秒")
        delay(duration)
    }
}
