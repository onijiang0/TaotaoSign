package com.mangi.taotaosign.task.customTasks

import com.mangi.taotaosign.model.ModelFields
import com.mangi.taotaosign.model.ModelGroup
import com.mangi.taotaosign.model.modelFieldExt.BooleanModelField
import com.mangi.taotaosign.task.ModelTask

/**
 * 手动任务模型
 * 用于在 UI 点击或独立调试时触发特定的子任务序列
 */
class ManualTaskModel : ModelTask() {
    private lateinit var runRabbit: BooleanModelField
    private lateinit var runNovel: BooleanModelField
    private lateinit var runFarm: BooleanModelField
    private lateinit var runCoin: BooleanModelField
    private lateinit var runD11: BooleanModelField

    override fun getName(): String = "手动调度任务"

    override fun getFields(): ModelFields {
        val fields = ModelFields()
        fields.addField(BooleanModelField("runRabbit", "兔兔挖肥料", true).also { runRabbit = it })
        fields.addField(BooleanModelField("runNovel", "看小说领肥料", true).also { runNovel = it })
        fields.addField(BooleanModelField("runFarm", "芭芭农场", true).also { runFarm = it })
        fields.addField(BooleanModelField("runCoin", "淘金币", true).also { runCoin = it })
        fields.addField(BooleanModelField("runD11", "双11活动", true).also { runD11 = it })
        return fields
    }

    override fun check(): Boolean = false // 绝不自动进入自动轮询队列

    override fun getGroup(): ModelGroup = ModelGroup.OTHER

    override fun getIcon(): String = "ManualTask.png"

    override suspend fun runSuspend() {
        val selectedTasks = mutableListOf<CustomTask>()
        if (::runRabbit.isInitialized && runRabbit.value) selectedTasks.add(CustomTask.FARM_RABBIT)
        if (::runNovel.isInitialized && runNovel.value) selectedTasks.add(CustomTask.FARM_NOVEL)
        if (::runFarm.isInitialized && runFarm.value) selectedTasks.add(CustomTask.FARM_TASK)
        if (::runCoin.isInitialized && runCoin.value) selectedTasks.add(CustomTask.COIN_TASK)
        if (::runD11.isInitialized && runD11.value) selectedTasks.add(CustomTask.D11_TASK)

        ManualTask.run(selectedTasks)
    }
}
