package com.mangi.taotaosign.util

/**
 * 交易/下单类任务识别器（铁律 5 的唯一实现出口）
 *
 * 背景：早期用 `title.contains("支付")` 做过滤，把「去支付宝红包抢现金」「逛支付宝会员频道」
 * 这类**阿里生态浏览任务**一起误杀了；后来退化成 `title.contains("买")` 又同样过宽
 * （「买卖闲置」「买家秀」都不是交易）。
 *
 * 规范：
 *  1. 绝不使用裸 `支付` / `买` / `购` 这类单字宽泛匹配；
 *  2. 只认**精确交易动作短语**，或 taskType / actionType / action URL 里的结构化交易标识；
 *  3. 命中「豁免短语」的优先放行（支付宝生态、内容浏览类）。
 */
object TradeTaskFilter {

    /** 精确交易动作短语：出现即视为真实下单/支付类任务 */
    private val PRECISE_TRADE_PHRASES = listOf(
        "去支付",
        "实付",
        "支付1分钱",
        "支付0.01",
        "支付一元",
        "立即购买",
        "立即下单",
        "确认订单",
        "提交订单",
        "确认支付",
        "支付定金",
        "支付尾款",
        "去付款",
        "待付款",
        "收银台",
        "拍下商品"
    )

    /**
     * 豁免短语：含「支付 / 买」字样但属于阿里生态浏览或内容消费，必须放行。
     * 例：「去支付宝红包抢现金」「逛支付宝会员频道」「买卖闲置」「买家秀」。
     */
    private val EXEMPT_PHRASES = listOf(
        "支付宝",
        "支付红包",
        "支付会员",
        "支付有礼",
        "支付频道",
        "支付专享",
        "买卖闲置",
        "买家秀",
        "买手",
        "买入门",
        "购买攻略"
    )

    /** taskType / actionType 中代表交易的结构化标识 */
    private val TRADE_TYPES = listOf(
        "task_trade",
        "trade",
        "task_order",
        "order",
        "task_buy",
        "buy"
    )

    /** action URL 中代表交易链路的路径特征 */
    private val TRADE_ACTION_MARKERS = listOf(
        "order.create",
        "order_confirm",
        "confirmOrder",
        "trade.create",
        "buy_now",
        "buyNow",
        "gotoPay",
        "cashier"
    )

    /**
     * 判断是否为交易/下单类任务。
     *
     * @param taskType  任务类型（item.taskType 或 taskParams.taskType）
     * @param actionType 动作类型（assets.actionType）
     * @param action    动作链接（assets.action）
     * @param title     任务标题
     * @param desc      任务描述（assets.desc，可为空）
     * @param assetsMode 资产模式（如 PURCHASE）
     * @return true 表示应跳过（纯接口无法完成，且强行请求会撞风控）
     */
    fun isTradeTask(
        taskType: String = "",
        actionType: String = "",
        action: String = "",
        title: String = "",
        desc: String = "",
        assetsMode: String = ""
    ): Boolean {
        // 1. 资产模式明确要求真实购买
        if (assetsMode.equals("PURCHASE", ignoreCase = true)) return true

        // 2. 结构化类型标识（最短匹配，不做模糊包含以免误伤）
        val typeLower = taskType.lowercase()
        val actionTypeLower = actionType.lowercase()
        if (TRADE_TYPES.any { typeLower == it || typeLower.contains("trade") || typeLower.contains("_order") }) return true
        if (actionTypeLower == "trade" || actionTypeLower.contains("purchase") && actionTypeLower.contains("pay")) return true

        // 3. 豁免判断（阿里生态 / 内容浏览优先放行）
        val text = "$title $desc"
        if (EXEMPT_PHRASES.any { text.contains(it) }) {
            // 即便是豁免文案，只要 action 命中真实交易链路仍需拦截
            if (!TRADE_ACTION_MARKERS.any { action.contains(it, ignoreCase = true) }) {
                return false
            }
        }

        // 4. action URL 命中真实交易链路
        if (TRADE_ACTION_MARKERS.any { action.contains(it, ignoreCase = true) }) return true

        // 5. 精确交易短语
        return PRECISE_TRADE_PHRASES.any { text.contains(it) }
    }

    /** 供日志使用的命中原因（便于真机排查为什么跳过） */
    fun describeMatch(
        taskType: String = "",
        actionType: String = "",
        action: String = "",
        title: String = "",
        desc: String = "",
        assetsMode: String = ""
    ): String {
        if (assetsMode.equals("PURCHASE", ignoreCase = true)) return "assetsMode=PURCHASE"
        val typeLower = taskType.lowercase()
        if (TRADE_TYPES.any { typeLower == it || typeLower.contains("trade") || typeLower.contains("_order") }) {
            return "taskType=$taskType"
        }
        val hit = TRADE_ACTION_MARKERS.firstOrNull { action.contains(it, ignoreCase = true) }
        if (hit != null) return "action 含 $hit"
        val text = "$title $desc"
        val phrase = PRECISE_TRADE_PHRASES.firstOrNull { text.contains(it) }
        if (phrase != null) return "标题/描述含「$phrase」"
        return ""
    }
}
