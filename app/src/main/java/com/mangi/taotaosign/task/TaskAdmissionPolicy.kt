package com.mangi.taotaosign.task

import com.mangi.taotaosign.util.TradeTaskFilter

/**
 * 统一任务准入判定器（白名单准入 + 未知任务保守跳过）。
 * 仅负责“该不该跑”的只读判定，不触发任何网络或结算逻辑。
 */
internal object TaskAdmissionPolicy {

    enum class Verdict {
        ALLOW,
        SKIP_FILTERED,
        SKIP_UNKNOWN
    }

    data class Decision(
        val verdict: Verdict,
        val reason: String
    )

    data class Descriptor(
        val id: String,
        val title: String,
        val desc: String,
        val taskType: String,
        val actionType: String,
        val action: String,
        val assetsMode: String,
        val androidAppName: String = ""
    )

    data class Switches(
        val allowBrowseSystem: Boolean = true,
        val allowBrowseItem: Boolean = true,
        val allowJump: Boolean = true,
        val allowShare: Boolean = false,
        val allowExternalApp: Boolean = false,
        val allowGame: Boolean = false,
        val allowSign: Boolean = false
    )

    private val EXTERNAL_SCHEMES = listOf(
        "ksnebula://", "snssdk", "imeituan://", "qtt://",
        "cainiao://", "baiduboxapp://", "fleamarket://", "alipays://"
    )

    private val EXTERNAL_TITLE_KEYWORDS = listOf(
        "快手", "美团", "头条", "趣头条", "菜鸟", "百度", "闲鱼", "支付宝", "蚂蚁庄园"
    )

    private val GAME_TITLE_KEYWORDS = listOf(
        "游戏", "玩一玩", "玩玩", "修仙", "打卡领手机",
        "斗地主", "消消乐", "麻将", "扑克", "捕鱼", "棋牌",
        "养小羊", "养羊", "养鸡", "养鱼", "养猪",
        "三国", "疯狂水世界", "合成大", "闯关",
        "贪吃蛇", "俄罗斯方块", "跳一跳", "连连看", "连连消",
        "找茬", "塔防", "打地鼠", "切水果", "割草",
        "玩一局", "玩一把"
    )

    internal fun isGameTask(
        taskType: String,
        actionType: String,
        action: String,
        title: String,
        desc: String = ""
    ): Boolean {
        val hasGameActionParam = action.contains("game", true) && !action.contains("bizCode=wangzhuan", true)
        return taskType.contains("customize", true) ||
            actionType.contains("NPC", true) ||
            actionType.contains("GAME", true) ||
            hasGameActionParam ||
            GAME_TITLE_KEYWORDS.any { title.contains(it) }
    }

    fun evaluate(d: Descriptor, s: Switches): Decision {
        // 1. 交易/下单类（硬拦截）
        if (TradeTaskFilter.isTradeTask(
                taskType = d.taskType,
                actionType = d.actionType,
                action = d.action,
                title = d.title,
                desc = d.desc,
                assetsMode = d.assetsMode
            )
        ) {
            val why = TradeTaskFilter.describeMatch(
                taskType = d.taskType,
                actionType = d.actionType,
                action = d.action,
                title = d.title,
                desc = d.desc,
                assetsMode = d.assetsMode
            )
            return Decision(Verdict.SKIP_FILTERED, "交易/下单类($why)")
        }

        // 2. 积分/资产兑换类（硬拦截，保护用户资产）
        if (d.taskType.contains("exchange", true) ||
            d.actionType.contains("EXCHANGE", true) ||
            d.title.contains("换能量") ||
            d.title.contains("积分换")
        ) {
            return Decision(Verdict.SKIP_FILTERED, "积分/资产兑换类")
        }

        // 3. 分享助力类
        val isShare = d.taskType.contains("share", true) ||
            d.actionType.contains("SHARE", true) ||
            d.title.contains("助力") ||
            d.title.contains("拉人") ||
            d.title.contains("邀请")
        if (isShare) {
            return if (s.allowShare) Decision(Verdict.ALLOW, "分享助力类")
            else Decision(Verdict.SKIP_FILTERED, "分享助力类，已由设置关闭")
        }

        // 4. 第三方外部 App 跳转类
        val isExternalApp = EXTERNAL_SCHEMES.any { d.action.startsWith(it, ignoreCase = true) } ||
            d.action.contains("goofish.com", ignoreCase = true) ||
            d.androidAppName.isNotEmpty() ||
            d.actionType.equals("ALIPAY_SWITCH", ignoreCase = true) ||
            d.actionType.equals("SYSTEM_SWITCH", ignoreCase = true) ||
            EXTERNAL_TITLE_KEYWORDS.any { d.title.contains(it) }
        if (isExternalApp) {
            return if (s.allowExternalApp) Decision(Verdict.ALLOW, "外部App跳转类")
            else Decision(Verdict.SKIP_FILTERED, "第三方外部App跳转类，已由设置关闭")
        }

        // 5. 游戏互动类
        if (isGameTask(d.taskType, d.actionType, d.action, d.title, d.desc)) {
            return if (s.allowGame) Decision(Verdict.ALLOW, "游戏互动类")
            else Decision(Verdict.SKIP_FILTERED, "游戏互动类，已由设置关闭")
        }

        // 6. 白名单准入
        return when (d.taskType) {
            "system_task_browse" ->
                if (s.allowBrowseSystem) Decision(Verdict.ALLOW, "逛店铺/逛频道类")
                else Decision(Verdict.SKIP_FILTERED, "逛店铺/逛频道类，已由设置关闭")
            "task_browse" ->
                if (s.allowBrowseItem) Decision(Verdict.ALLOW, "商品浏览类")
                else Decision(Verdict.SKIP_FILTERED, "商品浏览类，已由设置关闭")
            "task_jump", "system_task_open", "task_open" ->
                if (s.allowJump) Decision(Verdict.ALLOW, "端内跳转类")
                else Decision(Verdict.SKIP_FILTERED, "端内跳转类，已由设置关闭")
            "task_sign", "system_task_sign" ->
                if (s.allowSign) Decision(Verdict.ALLOW, "签到类")
                else Decision(Verdict.SKIP_FILTERED, "签到类，非浏览队列")
            else ->
                Decision(Verdict.SKIP_UNKNOWN, "未知任务类型(taskType=${d.taskType}, actionType=${d.actionType})")
        }
    }
}
