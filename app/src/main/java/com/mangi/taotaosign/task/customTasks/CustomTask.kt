package com.mangi.taotaosign.task.customTasks

/**
 * 桃桃签手动调试单任务枚举
 */
enum class CustomTask(val displayName: String, val desc: String) {
    FARM_RABBIT("兔兔挖肥料", "只读检查地洞兔子累积肥料 (满50自动领取)"),
    FARM_NOVEL("看小说领肥料", "阅读时长递增上报并领取各阶段肥料"),
    FARM_TASK("芭芭农场常规流程", "执行芭芭农场施肥、集肥料和签到全流程"),
    COIN_TASK("淘金币常规流程", "执行淘金币签到、金币庄园、购物任务"),
    D11_TASK("双11营销互动多轮", "执行双11会场场景多轮自适应推进任务"),
    D11_SINGLE_GOODS("双11：好物沉浸看", "只运行此活动项，不领取其他任务奖励"),
    D11_SINGLE_WANDER("双11：好物随心逛", "只运行此活动项，不领取其他任务奖励"),
    D11_SINGLE_SELECTED("双11：所选浏览任务", "仅运行列表中确认的浏览任务"),
    COIN_SINGLE_SELECTED("淘金币：所选浏览任务", "仅运行列表中确认的浏览任务"),
    FARM_SINGLE_SELECTED("农场：所选浏览任务", "仅运行列表中确认的浏览任务"),
    ALL_TASKS("全套整轮自动化", "顺序执行淘金币、芭芭农场、双11完整全流程")
}
