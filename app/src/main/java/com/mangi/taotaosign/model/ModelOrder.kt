package com.mangi.taotaosign.model

import com.mangi.taotaosign.task.AnswerAI.AnswerAI
import com.mangi.taotaosign.task.CoinTask
import com.mangi.taotaosign.task.D11Task
import com.mangi.taotaosign.task.FarmTask
import com.mangi.taotaosign.task.customTasks.ManualTaskModel

object ModelOrder {
    private val array = arrayOf(
        BaseModel::class.java,       // 调度设置
        CoinTask::class.java,        // 淘金币
        FarmTask::class.java,        // 芭芭农场
        D11Task::class.java,         // 双11活动
        AnswerAI::class.java,        // AI答题
        ManualTaskModel::class.java  // 手动调度
    )

    val allConfig: List<Class<out Model>> = array.toList()
}
