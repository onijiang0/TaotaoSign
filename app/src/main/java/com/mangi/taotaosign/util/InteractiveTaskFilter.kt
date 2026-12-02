package com.mangi.taotaosign.util

/**
 * 端内交互型任务识别器（铁律 8 的唯一实现出口）
 *
 * 这类任务的共同特征：服务端要求用户在**端内真实点击/加购/收藏商品、切换页面 Tab**
 * 才能完成打点。纯接口心跳 + trigger 无法复现点击流，强行提交只会拿到
 * `task_not_complete` / `REQUEST_SOURCE_REJECT`，在服务端留下违规异常记录。
 *
 * 规范：识别到即**主动跳过**，不 reportClick、不 queryItem、不 trigger。
 */
object InteractiveTaskFilter {

    /** 资产模式：需要真实购买/加购动作 */
    private const val MODE_PURCHASE = "PURCHASE"

    /** 描述/标题里命中即视为需要端内点击交互的组合 */
    private val CLICK_PRODUCT_PHRASES = listOf(
        "点击商品",
        "点击3个商品",
        "点击三个商品",
        "点击浏览商品",
        "点击进入商品",
        "点击查看商品",
        "点击加购",
        "加入购物车",
        "收藏商品",
        "浏览指定商品",
        "浏览3个商品",
        "浏览三个商品",
        "进店浏览商品",
        "浏览店铺商品"
    )

    /** 打开具体店铺/商品详情页才有的交互（需要真实页面停留与埋点） */
    private val ITEM_DETAIL_MARKERS = listOf(
        "item.taobao.com/item.htm",
        "detail.tmall.com/item.htm",
        "market.m.taobao.com/app/detail"
    )

    /**
     * 判断是否为端内交互型任务。
     *
     * @param taskType   任务类型
     * @param actionType 动作类型（VISIT / PLAINVISIT / CLICK 等）
     * @param action     动作链接
     * @param title      标题
     * @param desc       描述
     * @param assetsMode 资产模式
     * @return true 表示需要用户在端内真实点击才能完成，应跳过
     */
    fun isInteractiveTask(
        taskType: String = "",
        actionType: String = "",
        action: String = "",
        title: String = "",
        desc: String = "",
        assetsMode: String = ""
    ): Boolean {
        // 1. 资产模式明确要求购买
        if (taskType.equals("task_jump", ignoreCase = true) && actionType.equals("VISIT", ignoreCase = true) && assetsMode.equals(MODE_PURCHASE, ignoreCase = true)) return true

        val text = "$title $desc"

        // 2. 明文要求点击/加购/收藏商品
        if (CLICK_PRODUCT_PHRASES.any { text.contains(it) }) return true

        // 3. actionType 是 CLICK 类且有具体商品落地页
        val isClickAction = actionType.equals("CLICK", ignoreCase = true) ||
                actionType.equals("ITEM_CLICK", ignoreCase = true) ||
                actionType.contains("CLICK_ITEM", ignoreCase = true)
        if (isClickAction && ITEM_DETAIL_MARKERS.any { action.contains(it, ignoreCase = true) }) {
            return true
        }

        return false
    }

    /** 供日志输出命中原因 */
    fun describeMatch(
        taskType: String = "",
        actionType: String = "",
        action: String = "",
        title: String = "",
        desc: String = "",
        assetsMode: String = ""
    ): String {
        if (actionType.equals("VISIT", ignoreCase = true) && assetsMode.equals(MODE_PURCHASE, ignoreCase = true)) return "VISIT + PURCHASE"
        val text = "$title $desc"
        val phrase = CLICK_PRODUCT_PHRASES.firstOrNull { text.contains(it) }
        if (phrase != null) return "文案含「$phrase」"
        if (ITEM_DETAIL_MARKERS.any { action.contains(it, ignoreCase = true) }) {
            return "actionType=$actionType 指向商品详情页"
        }
        return ""
    }
}
