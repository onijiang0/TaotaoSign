package com.mangi.taotaosign.model

import com.mangi.taotaosign.BuildConfig
import com.mangi.taotaosign.model.modelFieldExt.BooleanModelField
import com.mangi.taotaosign.model.modelFieldExt.ChoiceModelField
import com.mangi.taotaosign.model.modelFieldExt.IntegerModelField
import com.mangi.taotaosign.model.modelFieldExt.IntegerModelField.MultiplyIntegerModelField
import com.mangi.taotaosign.model.modelFieldExt.ListModelField.ListJoinCommaToStringModelField
import com.mangi.taotaosign.model.modelFieldExt.StringModelField
import com.mangi.taotaosign.util.JumpExecutionMode
import com.mangi.taotaosign.util.ListUtil
import com.mangi.taotaosign.util.Log
import lombok.Getter

/**
 * 基础配置模块
 */
class BaseModel : Model() {
    override fun getName(): String {
        return "调度设置"
    }

    override fun getGroup(): ModelGroup {
        return ModelGroup.BASE
    }

    override fun getIcon(): String {
        return "BaseModel.png"
    }

    override fun getEnableFieldName(): String {
        return "启用模块"
    }

    override fun getFields(): ModelFields {
        val modelFields = ModelFields()
        // 1. 基础启停与宿主策略（父开关在前，子开关在后）
        modelFields.addField(autoTasksEnabled) // 自动任务总开关（只控制自动入口）
        modelFields.addField(autoRunOnHostStart) // 随宿主启动自动执行
        modelFields.addField(stayAwake) // 是否保持唤醒状态
        modelFields.addField(jumpExecutionMode) // 跳转任务执行策略
        modelFields.addField(externalCallbackQuickReturn) // 端外无倒计时跳转·快闪秒切秒回

        // 2. 调度时间与轮次
        modelFields.addField(taskExecutionRounds) // 任务执行轮数
        modelFields.addField(randomTaskDelay)
        modelFields.addField(randomTaskDelayPreset)
        modelFields.addField(randomTaskDelayMin)
        modelFields.addField(randomTaskDelayMax)
        modelFields.addField(enableParallelScheduling) // 板块交替执行开关
        modelFields.addField(modelSleepTime) // 模块休眠时间范围

        // 3. 容错与异常处理
        modelFields.addField(waitWhenException) // 异常发生时的等待时间
        modelFields.addField(errNotify) // 异常通知开关
        modelFields.addField(setMaxErrorCount) // 异常次数阈值

        // 4. 通知、气泡与日志
        modelFields.addField(enableNotify) // 通知栏进度提示
        modelFields.addField(enableOnGoing) // 通知栏常驻禁删
        modelFields.addField(showToast) // 是否显示气泡提示
        modelFields.addField(toastOffsetY) // 气泡提示纵向偏移
        modelFields.addField(toastPerfix) // 气泡提示前缀
        modelFields.addField(recordLog) // 是否记录运行日志
        modelFields.addField(languageSimplifiedChinese) // 只显示中文并设置时区

        // 5. 开发者调试与抓包（收拢至底部，开启完整抓包后展开子项）
        modelFields.addField(debugMode) // 是否开启抓包调试模式
        modelFields.addField(newRpc) // 是否启用新接口
        modelFields.addField(balanceSample) // 被动提取余额候选字段
        modelFields.addField(sendHookData) // 启用Hook数据转发
        modelFields.addField(sendHookDataUrl) // Hook数据转发地址
        modelFields.addField(rawLogNoMask) // 测试模式：关闭日志脱敏
        return modelFields
    }

    interface TimedTaskModel {
        companion object {
            const val SYSTEM: Int = 0
            const val PROGRAM: Int = 1
            val nickNames: Array<String?> = arrayOf<String?>("🤖系统闹钟(亮屏也容易被清理)", "📦程序计时(默认·推荐)")
        }
    }

    companion object {
        private const val TAG = "BaseModel"

        val randomTaskDelay = BooleanModelField("randomTaskDelay", "任务随机延迟", true,
            "控制任务分类切换和部分任务轮次的随机等待；关闭后仍保留最低等待。")
        val randomTaskDelayPreset = ChoiceModelField("randomTaskDelayPreset", "随机延迟档位", 1,
            arrayOf("较短", "标准（默认）", "较长", "自定义"),
            "标准：分类间 20～40 秒，任务轮次间 10～20 秒。自定义最短不可大于最长；较长等待可能触发任务超时。")
        val randomTaskDelayMin = IntegerModelField("randomTaskDelayMin", "自定义最短等待（秒）", 10, 1, 300)
        val randomTaskDelayMax = IntegerModelField("randomTaskDelayMax", "自定义最长等待（秒）", 40, 1, 300)

        /**
         * 随宿主启动自动执行
         */
        @Getter
        val autoRunOnHostStart: BooleanModelField = BooleanModelField("autoRunOnHostStart", "随宿主启动自动执行", false, "需要先开启此账号自动任务。")

        /** Global gate for scheduler-originated runs; manual one-shot runs bypass it. */
        @Getter
        val autoTasksEnabled: BooleanModelField = BooleanModelField(
            "autoTasksEnabled",
            "此账号自动任务",
            false,
            "控制此账号的自动执行；关闭后仍可手动运行。"
        )

        /**
         * 启用后台定时/间隔轮询 (可选)
         */
        @Getter
        val enableTimerSchedule: BooleanModelField = BooleanModelField("enableTimerSchedule", "启用后台定时轮询", false)

        /**
         * 兜底开关：系统闹钟。
         *
         * 默认 false。开启后 scheduleUnified() 才会走 AlarmManager 注册系统闹钟。
         * 关着的时候完全用程序计时（协程 + WakeLock），不注册任何闹钟。
         *
         * 【什么时候才需要开】
         *   程序计时依赖宿主淘宝进程存活。如果淘宝被杀/被冻结，协程也跟着停，
         *   此时定时任务不会跑。只有确认「任务完全不跑、且不能保持淘宝存活」时，
         *   才把它打开作为兜底。
         *
         * 【为什么默认关】
         *   MIUI 等国产 ROM 的省电策略会在熄屏/切后台时批量清理第三方闹钟
         *   （实测：闹钟设下去十几秒就被 alarm_cancelled 清掉），
         *   既不准时，也会让状态机误以为已安排，反而掩盖真实问题。
         */
        @Getter
        val enableSystemAlarmFallback: BooleanModelField =
            BooleanModelField(
                "enableSystemAlarmFallback",
                "兜底：启用系统闹钟(默认关)",
                false,
                "仅当任务完全不跑时才开启。默认使用程序计时（进程内协程），不注册任何闹钟；\n" +
                    "打开后还需把上方「定时任务模式」改成系统闹钟才会生效。\n" +
                    "注意：MIUI 等系统会在熄屏/切后台时清理第三方闹钟，开启后也未必准时。"
            )

        /**
         * 是否保持唤醒状态
         */
        @Getter
        val stayAwake: BooleanModelField = BooleanModelField("stayAwake", "保持唤醒", true)

        @Getter
        val jumpExecutionMode: ChoiceModelField = ChoiceModelField(
            "jump_execution_mode",
            "跳转任务执行策略",
            JumpExecutionMode.SMART_FAKE.code,
            JumpExecutionMode.labels,
            "全部虚假跳转（默认）：所有跳转任务均在淘宝前台内静默模拟并尝试服务端结算，不切出外部App，避免后台断网；仅伪装可完成项：直接跳过强回调外部App；混合模式：仅支付宝/快手等强回调任务拉起外部App后自动切回。"
        )

        @Getter
        val externalCallbackQuickReturn: BooleanModelField = BooleanModelField(
            "external_callback_quick_return",
            "端外无倒计时跳转·快闪秒切秒回",
            false,
            "仅针对支付宝/百度/快手/美团/头条等「不带浏览倒计时」的端外强回调跳转：关闭(方案1)全程假跳转不切出且无倒计时假跳转提速至2秒；开启(方案2)将这类任务统一排到本轮最后，无动画快闪拉起目标App约1.2秒后立即自动拉回淘宝并等待回前台再复查。注：Android 系统限制无法完全隐身后台拉起第三方界面，建议为淘宝开启「后台弹出界面」权限实现全自动秒回。"
        )

        @Getter
        val fakeExternalJump: BooleanModelField = BooleanModelField(
            "fake_external_jump",
            "跳转任务使用虚假跳转",
            true,
            "开启后，外部App及部分跳转任务仅在进程内模拟跳转与停留，保持淘宝前台不变，避免切后台断网或打断使用；关闭后将真实拉起外部应用。"
        )

        /**
         * 手动触发是否自动安排下次执行
         */
        @Getter
        val manualTriggerAutoSchedule: BooleanModelField = BooleanModelField("manualTriggerAutoSchedule", "手动触发后安排下次执行", false)

        /**
         * 执行间隔时间（分钟）
         */
        @Getter
        val checkInterval: MultiplyIntegerModelField = MultiplyIntegerModelField("checkInterval", "执行间隔(分钟)", 60, 1, 12 * 60, 60000)

        /**
         * 任务执行轮数配置
         */
        @Getter
        val taskExecutionRounds: IntegerModelField = IntegerModelField("taskExecutionRounds", "任务执行轮数", 1, 1, 99) //1轮就好，没必要2轮

        /**
         * 定时执行的时间点列表
         */
        @Getter
        val execAtTimeList: ListJoinCommaToStringModelField = ListJoinCommaToStringModelField(
            "execAtTimeList", "定时执行(关闭:-1)", ListUtil.newArrayList<String?>(
                "0010", "0030", "0100", "0700", "0730", "1200", "1230", "1700", "1730", "2000", "2030", "2359"
            )
        )

        /**
         * 定时唤醒的时间点列表
         */
        @Getter
        val wakenAtTimeList: ListJoinCommaToStringModelField = ListJoinCommaToStringModelField(
            "wakenAtTimeList", "定时唤醒(关闭:-1)", ListUtil.newArrayList<String?>(
                "0010", "0030", "0100", "0650", "2350" // 添加多个0点后的时间点
            )
        )



        /**
         * 并发调度总开关。
         *
         * 默认 false：保持原有行为 —— 所有大类串行（农场 → 双11 → 淘金币），
         * 同一时间只有一个请求链在跑，风控最安全。
         *
         * 开启后按 parallelLanes 的车道划分并发执行：
         * 每个车道内部仍然严格串行（一个任务做完再做下一个），
         * 不同车道之间同时进行。
         */
        @Getter
        val enableParallelScheduling: BooleanModelField =
            BooleanModelField(
                "enableParallelScheduling",
                "板块交替执行（农场/金币轮流跑）",
                false,
                "默认关闭，按板块顺序逐个跑完。开启后农场与淘金币按单项任务交替推进，任意时刻仍只执行 1 个任务，不增加并发请求密度；跑完即止。"
            )

        /**
         * 并发车道划分。
         *
         * 格式：用 | 分隔车道，车道内用 , 分隔板块关键词。
         * 板块关键词支持：农场 / 双11 / 金币 / 其他（大小写不敏感）。
         *
         * 举例：
         *   "农场|金币"           → 2 条车道：农场单独一条、淘金币单独一条（1+1 同时跑）
         *   "农场|金币,双11"       → 2 条车道：农场一条；淘金币和双11 在同一条车道内串行
         *   "农场,双11|金币"       → 2 条车道：农场和双11 串行在一条；淘金币另一条
         *   "农场|金币|双11"       → 3 条车道：三个板块完全并行
         *
         * 未在配置里出现的板块会被自动归入「其他」车道（与未配置的其他板块串行），
         * 因此不会漏跑。
         */
        @Getter
        val parallelLanes: StringModelField =
            StringModelField(
                "parallelLanes",
                "并发车道划分",
                "农场|金币",
                "用 | 分隔车道，车道内用 , 分隔板块；关键词：农场 / 双11 / 金币 / 其他。\n" +
                    "例：农场|金币 = 两个板块同时跑；农场|金币,双11 = 农场一条，金币和双11 在另一条串行；\n" +
                    "农场|金币|双11 = 三个板块全并行。未写到的板块自动归入「其他」车道。"
            )

        /**
         * 模块休眠时间范围
         */
        @Getter
        val modelSleepTime: ListJoinCommaToStringModelField =
            ListJoinCommaToStringModelField("modelSleepTime", "模块休眠时间(范围|关闭:-1)", ListUtil.newArrayList<String?>("0200-0201"))

        /**
         * 定时任务模式选择
         *
         * 默认 PROGRAM（程序计时）：纯进程内协程 + WakeLock 计时，不注册任何 AlarmManager 闹钟。
         * 宿主的进程还在跑（亮屏/前台/后台存活）就能准时触发，不会被 MIUI 省电批量清理闹钟。
         * SYSTEM 仅在「程序计时完全不跑、确实需要系统闹钟」时才手动切换。
         */
        @Getter
        val timedTaskModel: ChoiceModelField = ChoiceModelField("timedTaskModel", "定时任务模式", TimedTaskModel.Companion.PROGRAM, TimedTaskModel.Companion.nickNames)

        /**
         * 异常发生时的等待时间（分钟）
         */
        @Getter
        val waitWhenException: MultiplyIntegerModelField = MultiplyIntegerModelField("waitWhenException", "异常等待时间(分钟)", 60, 0, 24 * 60, 60000)

        /**
         * 异常通知开关
         */
        @Getter
        val errNotify: BooleanModelField = BooleanModelField("errNotify", "开启异常通知", false)

        @Getter
        val setMaxErrorCount: IntegerModelField = IntegerModelField("setMaxErrorCount", "异常次数阈值", 8)

        /**
         * 启用ARiver网络调试桥接
         */
        @Getter
        val newRpc: BooleanModelField = BooleanModelField("newRpc", "ARiver 桥接调试", false, "需同时开启完整抓包；修改后需重启淘宝。")

        /**
         * 是否开启抓包调试模式
         */
        @Getter
        val debugMode: BooleanModelField = BooleanModelField("debugMode", "本地抓包调试", false, "保存设置后，在「日志」查看抓包文件中已记录的请求和响应数量。外部转发由独立开关控制。")

        val balanceSample: BooleanModelField = BooleanModelField("balanceSample", "余额字段采样", false, "需同时开启本地抓包调试；仅从脱敏报文里提取候选数值，不主动运行任务。采样完成后请关闭。")


        /**
         * 是否记录record日志
         */
        @Getter
        val recordLog: BooleanModelField = BooleanModelField("recordLog", "记录运行日志", true, "关闭后统一日志不再记录运行过程，仅保留必要的错误与诊断输出。")

        /**
         * 是否显示气泡提示
         */
        @Getter
        val showToast: BooleanModelField = BooleanModelField("showToast", "显示屏幕短提示", true, "保存、导出等操作后在屏幕底部短暂显示一行文字，不会进入通知栏。")

        @Getter
        val toastPerfix: StringModelField = StringModelField("toastPerfix", "短提示前缀", null)

        /**
         * 气泡提示的纵向偏移量
         */
        @Getter
        val toastOffsetY: IntegerModelField = IntegerModelField("toastOffsetY", "短提示纵向位置", 99)

        /**
         * 只显示中文并设置时区
         */
        @Getter
        val languageSimplifiedChinese: BooleanModelField = BooleanModelField("languageSimplifiedChinese", "只显示中文并设置时区", true)

        /**
         * 通知栏任务进度显示
         */
        @Getter
        val enableNotify: BooleanModelField = BooleanModelField("enableNotify", "通知栏任务进度显示", true)

        /**
         * 是否开启状态栏常驻禁删
         */
        @Getter
        val enableOnGoing: BooleanModelField = BooleanModelField("enableOnGoing", "通知栏常驻禁删(默认关)", false)

        /**
         * 测试模式：关闭日志脱敏。
         *
         * 默认关闭。开启后抓包/RPC 日志写入原始值（asac、token、userId、手机号等不再替换为
         * [REDACTED]），仅供本地调试比对真实报文使用。日志文件位于
         * /sdcard/Android/media/com.taobao.taobao/TaotaoSign/log/，明文凭证可能被其他应用读取，
         * 测试完毕请立即关闭并清理日志。
         */
        @Getter
        val rawLogNoMask: BooleanModelField = BooleanModelField(
            "rawLogNoMask",
            "测试模式：关闭日志脱敏",
            false,
            "危险：日志可能包含原始凭证和个人信息。确认后最多开启15分钟，过期自动恢复脱敏；已有明文日志不会自动删除。如未生效请保存后重启淘宝。"
        )

        @Getter
        val sendHookData: BooleanModelField = BooleanModelField("sendHookData", "转发调试数据到外部地址", false, "把调试数据发给下方你自己搭建的接收端，不属于本地抓包；需同时开启本地抓包调试和 ARiver 桥接调试，修改后重启淘宝。")

        @Getter
        val sendHookDataUrl: StringModelField = StringModelField("sendHookDataUrl", "Hook数据转发地址", "http://127.0.0.1:9527/hook")

        /**
         * 清理数据，在模块销毁时调用。
         */
        @JvmStatic
        fun destroyData() {
            try {
                Log.record(TAG, "🧹清理所有数据")
            } catch (e: Exception) {
                Log.printStackTrace(e)
            }
        }
    }
}
