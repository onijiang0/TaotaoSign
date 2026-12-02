# TaotaoSign 修复记录 2026-12-02

基线：TaotaoSign-main 源码快照，版本 0.9.9 (3850)，运行版 3860。
设备：Android 17，arm64（宿主应用 10.68.0）。

---

## 问题 1：待核实记录永久累积，任务被静默挡住

### 现象

coin.log 大量出现：

    ⚠️ 任务[好物沉浸看] 上次结算待核实，停止重复提交
    ⚠️ 任务[去签到领红包] 上次结算待核实，停止重复提交
    ⚠️ 任务[搜一搜你心仪的宝贝] 上次结算待核实，停止重复提交

任务在列表里但一条都不执行。

### 证据

/data/data/com.taobao.taobao/files/pending-settlements/ 累积 30 个 .pending 标记，
最早 2026-11-02，最新 2026-12-02 09:22。分类：

| 类别 | 数量 |
|---|---|
| coin | 12 |
| farm-sign | 8 |
| coin-award | 3 |
| farm-award | 3 |
| coin-sign | 2 |
| d11 | 2 |
| farm | 1 |

### 根因

PendingSettlementJournal 的 TTL 是 30 分钟，且判定条件只有
CoinProgressReview.classify(...) == COMPLETE。

两条路径都会导致标记永久无法解除：

1. 单个任务跑满一小时是常态，30 分钟后标记就过期并放行，机制等于失效；
2. 历史标记绑定的 scene（如 5365）已不在当期 scene.query 返回里，
   classify 永远返回 UNCONFIRMED（而不是"该项已不存在"），标记永不解除。

### 修复

- MARKER_TTL_MS：30 分钟 → 4 小时，并新增跨天即过期（dayKey 比较）
- CoinProgressReview：scene.query 请求成功但返回列表里找不到该 deliveryId 时
  返回 COMPLETE（该项已不在当期活动），不再返回 UNCONFIRMED
- CoinTask / D11Task / FarmTask：拆开 confirmed && resolve 的短路写法，
  确认完成即清除标记并按完成处理；只有未确认才走"停止重复提交"
- PendingCommandReceiver：手动解除时不再把"清 flag 成功"当作删除前置条件

---

## 问题 2：模块自身请求 100% 失败（未解决，待编译验证）

### 现象

record.log 中模块自己发起的 mtop 调用全部返回：

    [Mtop状态] mtop.taobao.pentaprism.scene.query response=present ret=null body=null
              retCode=ANDROID_SYS_NETWORK_ERROR retMsg=网络竟然崩溃了
              networkError=true errorClass=network responseCode=other sessionInvalid=false

统计：65 条 [Mtop状态]，65 条 body=null，0 条成功。

下游表现：

    ⚠️ 淘金币任务[淘金币趣味课堂] 开始请求未确认，停止后续心跳和结算
    ⚠️ 累计奖励复查失败：查询响应未解析出任务列表（列表为空）
    ❌ 任务[淘金币-Round1]执行失败   ✅ 成功: 0 | ❌ 失败: 2

### 已排除的原因

| 假设 | 结论 | 证据 |
|---|---|---|
| 网络故障 | 排除 | ping 223.5.5.5 0 丢包 26ms；curl https://mtop.taobao.com/ http=302 connect=0.038s |
| unit 路由错误 | 排除 | MtopUnitConfig.xml 167 条映射中 pentaprism/coingame 无专属 unit（UNIT_CENTER 134 / UNIT_TRADE 32 / UNIT_GUIDE 1） |
| session 过期 | 排除 | mtop_e_t 未到期，日志 sessionInvalid=false |
| 实例状态脏 | 排除 | 冷启动重启宿主应用后现象完全一致 |

### 剩余假设

MtopBridge.requestObject 使用 Mtop.instance(Context) 取默认实例：

    Class<?> mtopC = cl.loadClass("mtopsdk.mtop.intf.Mtop");
    Object mtop = XposedHelpers.callStaticMethod(mtopC, "instance", ctx);

宿主真实调用走多实例（Mtop.instance(ctx, instanceTag) / getMultiInstance()）。
默认实例可能是未完成网络栈初始化的空壳：syncRequest 返回非 null 响应对象，
但底层 ANet 从未初始化，SDK 直接填入 ANDROID_SYS_NETWORK_ERROR。

同时 logcat 中 grep -i "mtop|anet" 为 0 条，说明请求根本没有进入网络层。

此假设尚未通过探针证实。

### 已做的容错改动（不改协议语义）

MtopAttemptPolicy
- maxAttempts 保持返回 1（写操作零重试不变）
- 新增 maxQueryAttempts：只读接口最多 3 次
- 新增 retryable：仅当 body == null 且 retCode 属于
  ANDROID_SYS_NETWORK_ERROR / ANDROID_SYS_NO_NETWORK /
  ANDROID_SYS_NETWORK_TIMEOUT / FAIL_SYS_NO_NETWORK 时允许重试

MtopBridge
- 新增 MUTATING_APIS 白名单，按 api 名区分读写
- 只读接口失败且可重试时打印 第 N/3 次 并重试

RequestFailureCircuit
- 新增独立的 networkFailure() 计数，不占用业务失败额度
- 网络失败需达 3 × 阈值（默认 24）才熔断，业务失败仍为 8

RequestManager
- executeRpc 拆出网络分支：body 为空或 retCode 为网络类时走
  handleNetworkFailure，不计入业务失败
- 新增 extractRetCode / isNetworkRetCode

---

## 构建状态

未编译。当前环境 aapt2 只有 x86_64 版本：

    Machine: Advanced Micro Devices X86-64
    uname -m: aarch64
    Exec format error

Gradle 9.7.1 + JDK 21 + Android SDK 36 均已就绪，构建执行到
:app:processDebugResources 时因 aapt2 架构不匹配失败：

    AAPT2 aapt2-8.9.3-12782657-linux Daemon #0: Unexpected error output:
      .../aapt2: 1: Syntax error: "(" unexpected
    > Task :app:processDebugResources FAILED

MT 管理器亦不支持：lib/arm64/ 下无 aapt2，其资源编辑为自研轻量实现，
无法从源码完整构建。

### 下一步

1. 用 javac + d8 编译最小探针 dex，运行时动态加载，
   打印 Mtop.getMultiInstance() 的实例列表与初始化状态
2. 确认实例假设后，再决定正式修复方式
3. 或改在 x86_64 机器上完成完整构建

---

## 文件清单

改动 10 个文件：

    app/src/main/java/com/mangi/taotaosign/hook/rpc/bridge/MtopBridge.java
    app/src/main/java/com/mangi/taotaosign/hook/rpc/bridge/MtopAttemptPolicy.java
    app/src/main/java/com/mangi/taotaosign/hook/RequestManager.kt
    app/src/main/java/com/mangi/taotaosign/hook/RequestFailureCircuit.kt
    app/src/main/java/com/mangi/taotaosign/hook/PendingCommandReceiver.kt
    app/src/main/java/com/mangi/taotaosign/task/PendingSettlementJournal.kt
    app/src/main/java/com/mangi/taotaosign/task/CoinProgressReview.kt
    app/src/main/java/com/mangi/taotaosign/task/CoinTask.kt
    app/src/main/java/com/mangi/taotaosign/task/D11Task.kt
    app/src/main/java/com/mangi/taotaosign/task/FarmTask.kt

备份（改动前原始文件）：

    .bak-1202/       PendingSettlementJournal.kt, CoinTask.kt
    .bak-1202b/      MtopBridge.java, MtopAttemptPolicy.java,
                     RequestManager.kt, RequestFailureCircuit.kt

日志（已脱敏，凭据为 [REDACTED]）：

    diagnostics/logs/record_before_restart.log   重启前完整日志 1300 行
    diagnostics/logs/record_full.log             重启后日志
    diagnostics/logs/coin.log                    淘金币任务日志
    diagnostics/logs/farm.log                    芭芭农场日志
    diagnostics/logs/error.log                   错误汇总
    diagnostics/logs/debug.log                   调试日志
    diagnostics/logs/logcat_baseline.txt         系统日志基线 40s
