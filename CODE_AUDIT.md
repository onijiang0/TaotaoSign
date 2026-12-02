> 历史记录：本文保留 2026-10-22 审计时的结论，不代表当前源码状态。历史凭据示例已脱敏。

# 桃桃签 tts2 代码审计报告

- 审计时间：2026-10-22 23:00 ~ 23:40
- 代码基线：`C:\tts2`（fork 芝麻粒 → 宿主适配版，193 个源文件）
- 方法：全库反模式扫描 + 核心链路逐段人工阅读（hook / task / data / util / ui / server）
- 结论：**发现 20 个问题，本轮修复 12 个（含 6 个 P0）**，全部编译通过并已装机（`0.9.9-debug`，23:33）

---

## 一、已修复（P0 严重 / P1 高）

| # | 级别 | 位置 | 问题 | 修法 |
|---|---|---|---|---|
| 1 | **P0** | `hook/RequestManager.kt:56-80` | 成功判定只看"返回是否为空"。mtop 失败时 body 里是 `ret:["FAIL_*"]` 但非空 → 失败被当成功，`errorCount` 永远归零，**熔断形同虚设** | 新增 `isMtopFailure()`：body 里 `ret` 段含 `FAIL` 即判失败，计失败数并入熔断 |
| 2 | **P0** | `hook/RequestManager.kt:35-42` | `offline` 时无条件 `resetOffline()`（连 errorCount 一起清零）。任何一次请求都会抹掉熔断状态 | 改为：offline 拦截本次请求 + 计一次失败，取消防线式重置 |
| 3 | **P0** | `task/TaskRunnerAdapter.java:66-110` | 每次 `new TaskRunnerAdapter()` 各自持有 `currentJob`，而调用点（冷启动延迟 / 前台唤醒 / 手动触发 / 定时调度 / 广播）全是新实例 → `stop()` 只取消自己那把 → **多个 Runner 并发跑同一批任务**（重复 reportClick/trigger，必撞风控） | 加静态 `sGlobalJob` + `GLOBAL_LOCK`，全局互斥：已有任务在跑则忽略本次触发 |
| 4 | **P0** | `task/ModelTask.kt:62-70,250-280` + `task/TaskRunner.kt:130-175` | `job.join()` 不会抛任务内部异常（ModelTask 自己吞了），被"跳过"和"内部全失败"的任务都被计成成功 → **统计长期虚高**（日志里"成功50"含大量空跑） | ModelTask 增加 `lastRunSkipped` / `lastRunError`，TaskRunner 按任务真实状态分别计 成功/失败/跳过 |
| 5 | **P0** | `task/CoinTask.kt:442`、`task/FarmTask.kt:1434`、`task/D11Task.kt:267` | `reach_upper_limit_error`（用户今日已达任务上限）落到 else 分支被记成 **WARN 失败**，且不标记完成 → 每轮再撞一遍（实测日志里反复出现） | 三个任务统一识别 `reach_upper_limit`/`REACH_UPPER_LIMIT` → 打今日完成标记 + info 日志，不再重试 |
| 6 | **P1** | `hook/server/ModuleHttpServer.kt:14` + `hook/ApplicationHook.kt:1810` | 内置 HTTP 调试服务 **绑 0.0.0.0** + `secretToken=""`（`isBlank()` 直接放行）+ 无条件启动 → 同一 WiFi 下任何人可无鉴权访问调试接口 | 默认绑 `127.0.0.1`；仅 `BuildConfig.DEBUG` 或 `debugMode` 开启时才启动 |
| 7 | **P1** | `ui/MainActivity.kt:205-225` | 导出日志把整个 `record.log`（上限 7MB）塞进 `Intent.EXTRA_TEXT` → **TransactionTooLargeException，点导出必失败** | 改为后台线程复制到 `Download/桃桃签`，只回显路径 |
| 8 | **P1** | `ui/MainActivity.kt:270-300` | 导入统计：写 status/config + `Config.load()` 全在主线程（ANR 风险） | 整段移入后台线程，结果回主线程 toast |
| 9 | **P1** | `task/CoinTask.kt:485` | 协程里用 `Thread.sleep(800)` 阻塞线程且不可取消 | 函数改 `suspend` + `delay(800)` |
| 10 | **P2** | `task/ModelTask.kt:76` + `task/TaskRunner.kt` | `runCents` 非原子自增，且 TaskRunner 与 startTask 各加一次 → 运行次数翻倍且并发丢计数 | `@Synchronized addRunCents()`，去掉 TaskRunner 里重复调用 |
| 11 | **P2** | `task/TaskCommon.java` | 每个任务每次 `check()` 都 `Log.record` 两条（"获取XX配置"）→ 日志噪音与膨胀 | 降为 `Log.debug` |
| 12 | **P1** | `task/CoinTask.kt:419`、`FarmTask.kt:1420`、`D11Task.kt:261` | `AsacManager.invalidateAsac()` 定义了但 **0 处调用**：asac 过期后一整天撞同一个 `request_auth_failed`，不会重置重取 | 三个任务的 auth_failed 分支加 `AsacManager.invalidateAsac(...)` |

---

## 二、待修（已定位，未动）

| # | 级别 | 位置 | 问题 | 建议 |
|---|---|---|---|---|
| 13 | P1 | `data/Status.kt:497-510` | `setFlagToday` 每加一个标记就 `save()` 一次 → 全量 JSON 序列化 + 文件重写。一轮几十个标记 = 几十次写盘，`save()` 还是 `@Synchronized` 全局串行 | 500ms 合并写（`dirty` 标记 + 单定时器），进程退出前强制 flush |
| 14 | P1 | `data/Status.kt:441-447` | JSON 解析异常时直接 `resetAndSaveConfig()` → **当天全部幂等标记清零** → 重复领奖风险 | 解析失败先备份坏文件、重命名 `.bak`，并从内存已知状态重建，不清标记 |
| 15 | P1 | `data/Status.kt:44,420` | `INSTANCE` 单例 + `load()` 无锁、用 `readerForUpdating` 就地改 → 多线程同时 load 会状态撕裂 | `@Synchronized load()`，或 load 到新对象再原子替换引用 |
| 16 | P1 | `task/ModelTask.kt:44,82-87` | `taskScope` 非 `@Volatile`，`ensureTaskScope()` 检查-创建竞态 → 可能建出两个 scope，其中一个永不取消（偷跑） | `@Volatile` + 双检锁；`prepare()` 与 `ensureTaskScope()` 合并 |
| 17 | P1 | `task/ModelTask.kt:233-265` + `TaskRunner.kt:139-143` | `withTimeout(10min)` 取消的是调用方协程，任务跑在 `taskScope`（独立 SupervisorJob）→ 超时后**任务实际还在跑**，下一轮又启动同名任务 | `startTask` 接受外部 Job 或让 TaskRunner 持 scope；超时时显式 `stopTask()` 并等待其结束 |
| 18 | P2 | `hook/ApplicationHook.kt` ×19 | 空 `catch (_: Throwable) {}` 共 28 处（ApplicationHook 19 处），关键路径静默失败无法排查 | 至少 `Log.debug` 记录一行，hook 生命周期路径加 `printStackTrace` |
| 19 | P2 | `util/Logback.kt:120` | `isCleanHistoryOnStart = true`：每次启动清历史，跨天问题无法回溯 | 改为 false，靠 `maxHistory=3` 滚动 |
| 20 | P2 | `util/Notify.kt:115` | `PendingIntent` 用 `taobao://` 裸 scheme，多数 ROM 打不开宿主 | 改 `packageManager.getLaunchIntentForPackage("com.taobao.taobao")` |

---

## 三、观察项（非缺陷，记录备查）

- `MtopBridge` 非 SUCCESS 时仍返回 body 给业务（便于解析 errorCode），失败计数由 `RequestManager.isMtopFailure()` 兜住 —— 设计如此，勿再简化。
- `TaskRunner` 的 `MAX_CONCURRENCY = 2` 与 `ModelTask` 的 `executionMutex` 叠加，实际同任务串行、跨任务最多 2 并发，符合防风控预期。
- `Status.kt` 中约 40 个支付宝业务标记（animalSleep / reserve / ancientTree / antStall / greenFinance…）已无调用方，属历史残留，可批量清理。
- `OldRpcBridge` / `NewRpcBridge`（支付宝 RPC 桥）已无调用方（`initHandler` 只用 `MtopBridge`），可整组删除。
- `strings.xml` 中的旧品牌字符串已清理完毕，当前无残留。

---

## 四、验证

- 编译：`assembleDebug` 通过（仅 2 条 WebSettings deprecated 警告）
- 装机：已推送 `TaotaoSign-arm64-v8a-0.9.9-debug.apk`（23:33），与 `io.github.mangi.eta` 共存
- 待实机验证：下一轮日志应出现
  - `🎯 ... 已达今日上限(REACH_UPPER_LIMIT)，按完成处理`（替代 WARN 刷屏）
  - `⏸ 已有任务流程在执行中，忽略本次触发`（说明并发互斥生效）
  - 统计里"成功/失败/跳过"三项加起来等于任务数（不再虚高）

---

# 第二轮审计（23:50 ~ 00:10，源码被重写之后）

## A. 新版 CoinTask（321→352 行重写）引入的回归 —— 已修 5 项

| # | 级别 | 位置 | 问题 | 处理 |
|---|---|---|---|---|
| A1 | **P0** | `CoinTask.kt:38` | `private var latestAsac = "<redacted>"` **硬编码 asac**，不走 `AsacManager`（SPY 捕获/持久化）→ 写请求鉴权基本必失败 | 改为 `get() = AsacManager.latestAsac` |
| A2 | **P0** | `CoinTask.kt:110`、`:319` | `data.optJSONArray("model")`：2141 场景是数组没错，但**累计奖励 5365 的 model 是对象**（`taskType/asset/progress/subList`），`optJSONArray` 恒为 null → 累计奖励整段空转；主查询若返回对象也会直接 return | 新增 `modelList()`，数组/对象都兼容 |
| A3 | **P0** | `CoinTask.kt:216/284/341` | 用 `res.contains("SUCCESS")` 判业务成功 —— mtop 的 `ret` **恒为** `SUCCESS::调用成功`，业务失败（`request_auth_failed`/`reach_upper_limit`）也带 SUCCESS → 失败被标成完成、不再重试 | 新增 `isBizSuccess()`：有 `data.errorCode` 时只看 errorCode |
| A4 | P1 | `CoinTask.kt` 结算分支 | 无 `reach_upper_limit` 归类，上限被当失败反复撞 | 补 `🎯 已达今日上限，按完成处理` |
| A5 | P1 | `CoinTask.kt` bonus | 标记键 `coin::bonus::89233::<档位>` 不含 deliveryId，多任务同档位互相串标记 | 键改为 `coin::bonus::<deliveryId>::<档位>` |
| A6 | P1 | `CoinTask.kt` 被拒分支 | 无 asac 失效重置（`invalidateAsac` 全库仍只有定义） | 补 `invalidateAsac(appContext, ...)` |

## B. 新版 CoinTask 仍需确认 / 未改

| # | 级别 | 问题 |
|---|---|---|
| B1 | P1 | 淘金币主任务来源用 `pentaprism.scene.queryItem(sceneId=2141)` 且**不带 deliveryId/type**；原版主链是 `mtop.coingame.town.task2` → 可能查不到任务列表（需实机日志确认） |
| B2 | P2 | `coinFixup` 字段已定义但**没有任何使用点**（补任务开关是空的） |
| B3 | P2 | 领奖判定 `CAN_AWARD / PROCEED / has("rewards")` 过宽，容易对已完成任务反复调 award |
| B4 | P2 | `checkAndClaimBonus()` 的 award 请求没带 `asac` 字段（活动奖通常要） |

## C. 上一轮遗留（已定位，未修）

| # | 级别 | 位置 | 问题 |
|---|---|---|---|
| C1 | P1 | `data/Status.kt:497` | 每个 flag 一次全量 JSON 序列化 + 写盘（一轮几十次），需 500ms 合并写 |
| C2 | P1 | `data/Status.kt:441` | JSON 解析异常 → `resetAndSaveConfig()` 清空**当天全部幂等标记** → 重复领奖风险 |
| C3 | P1 | `data/Status.kt:420` | `load()` 无锁 + `readerForUpdating` 就地改，多线程撕裂 |
| C4 | P1 | `task/ModelTask.kt:44` | `taskScope` 非 `@Volatile`，`ensureTaskScope()` 检查-创建竞态，可能留下永不取消的 scope |
| C5 | P1 | `task/ModelTask.kt:233` | `withTimeout(10min)` 取消不到 `taskScope` 内的任务，超时后任务仍在跑 |
| C6 | P2 | `hook/ApplicationHook.kt` ×19 | 空 `catch (_: Throwable) {}`（全库 28 处），关键路径静默失败 |
| C7 | P2 | `util/Logback.kt:120` | `isCleanHistoryOnStart=true`，每次启动清历史日志 |
| C8 | P2 | `util/Notify.kt:115` | PendingIntent 用 `taobao://` 裸 scheme，多数 ROM 打不开 |
| C9 | P2 | `data/Status.kt` | 约 40 个支付宝业务标记（animalSleep/reserve/ancientTree/antStall/greenFinance…）已无调用方 |
| C10 | P2 | `hook/rpc/bridge/Old/NewRpcBridge` | 支付宝 RPC 桥已无调用方（只用 MtopBridge），可整组删 |

## D. 构建环境问题（今天实际踩到两次）

- 同一目录 `/c/tts2` 被**两个会话同时 gradle build** → `R.jar` 被 `clean` 掉报 `Internal compiler error: R.jar 找不到`；Kotlin 输出目录被占用报 `Unable to delete directory ... kotlin-classes\debug`。
- 判据：`tasklist` 里出现 `gradlew.bat clean :app:assemble...` 的 java 进程。等它结束再构建即可。
- 期间我误生成过 `task/CoinTask.recovered.kt`（恢复乱码时的临时文件）已删除，勿提交。

## E. 本轮验证

- `assembleDebug` **通过**，APK `00:07`，已装载（`com.mangi.taotaosign` 0.9.9-debug）。
- 上一轮修复仍在位：`RequestManager.isMtopFailure`、`TaskRunnerAdapter.sGlobalJob`、`ModelTask.lastRunSkipped/lastRunError`、Farm/D11 上限归类、HTTP 绑 127.0.0.1、导出/导入线程化。
