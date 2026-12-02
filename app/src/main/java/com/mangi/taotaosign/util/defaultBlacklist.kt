package com.mangi.taotaosign.util

/**
 * 手机淘宝默认黑名单列表（包含不可自动化或需真实购买/下载第三方的任务）
 */
val defaultBlacklist = setOf(
    // 农场不可自动化任务
    "ORCHARD_NORMAL_KUAISHOU_MAX",  // 逛一逛快手
    "ORCHARD_NORMAL_DIAOYU1",       // 钓鱼1次
    "ZHUFANG3IN1",                  // 添加农场小组件并访问
    "12172",                        // 逛助农好货得肥料
    "12173",                        // 买好货
    "70000",                        // 逛好物最高得1500肥料（XLIGHT）
    "TOUTIAO",                      // 逛一逛今日头条
    "ORCHARD_NORMAL_ZADAN10_3000",  // 农场对对碰
    "TAOBAO2",                      // 逛一逛闲鱼
    "TAOBAO",                       // 下载阿福
    "ORCHARD_NORMAL_JIUYIHUISHOU_VISIT", // 旧衣服回收
    "ORCHARD_NORMAL_SHOUJISHUMAHUISHOU", // 数码回收
    "ORCHARD_NORMAL_TAB3_ZHIFA",    // 看视频领肥料
    "ORCHARD_NORMAL_AQ_XIAZAI",     // 下载AQ

    // 需真实下单支付/租赁的任务 (黑名单兜底)
    "买限时折扣好物",
    "买好货",
    "下单立得",
    "真实购买"
)
