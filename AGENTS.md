# 桃桃签 (TaotaoSign) 开发者与 AI Agent 协作维护指南

本文档专为 **AI Coding Agent**（如 Antigravity, Claude Code, Cursor, Windsurf, GitHub Copilot 等）编写。在阅读或修改任何业务代码之前，**必须完整阅读并遵守本文档中的架构原则与避雷铁律**。

---

## 1. 项目全貌与技术架构

- **项目定位**：基于 LSPosed (Xposed) 的宿主应用全自动化任务与签到模块。
- **运行环境**：
  - 宿主应用：宿主应用 (Android arm64-v8a)
  - 架构机制：Xposed hook 挂载进宿主进程，利用宿主原生已登录的会话与签名体系（`mtopsdk.mtop.intf.MtopBuilder`），通过反射发起同源请求，从源头上杜绝风控滑块。
- **项目结构**：
  - `app/src/main/java/com/mangi/taotaosign/hook/`：Xposed 注入点、Mtop 抓包 (SPY)、ASAC 凭据管理、RequestManager 网关调用。
  - `app/src/main/java/com/mangi/taotaosign/task/`：核心业务任务模块。
    - `TaskRunner.kt` / `CoroutineTaskRunner`：总调度器（大类串行调度、超时管理、安全冷却）。
    - `D11Task.kt`：双11狂欢加抵/能量活动任务模块。
    - `CoinTask.kt`：淘金币任务（金币小镇 2141/5365 场景、签到、累计里程碑）。
    - `FarmTask.kt`：芭芭农场（肥料任务、兔子挖肥、小说阅读、施肥）。
    - `BrowseHeartbeat.kt`：拟真 15 秒停留心跳管理器。
  - `app/src/main/java/com/mangi/taotaosign/util/ActivityJumpHelper.kt`：第三方外部独立 App（闲鱼、支付宝、百度、快手等）真实唤起与自动切回闭环。
  - `app/src/main/java/com/mangi/taotaosign/data/Status.kt`：本地跨会话状态记忆（当日完成/当日拒绝/当日领奖）。

---

## 2. Pentaprism 网关标准协议链路（绝对不可随意篡改）

淘系任务（双11、淘金币、芭芭农场）绝大多数基于统一的 **Pentaprism (五棱镜)** 活动中台网关。完整闭环为：

```
1. 列表盘点: mtop.taobao.pentaprism.scene.query (获取 model 列表与 taskParams)
2. 激活上报: mtop.taobao.pentaprism.scene.reportClick
3. 查验打点: mtop.taobao.pentaprism.scene.queryItem (必须携带 originQueryId, hd_from_id, isReportExposure="true")
4. 真实停留:
   ├─ 端内浏览: BrowseHeartbeat.sendHeartbeats (15秒脉冲心跳)
   └─ 外部跳转: ActivityJumpHelper.jumpToExternalApp (唤起外部 App 并 4.5s 自动返回)
5. 结算入账: mtop.taobao.pentaprism.scene.trigger (NonCancellable 原子段保护)
6. 阶段领奖: mtop.taobao.pentaprism.scene.award (仅在进度达到 awardThreshold 时发起)
```

---

## 3. Agent 核心避雷八大铁律 (Golden Rules)

新 Agent 在修改代码时，**严禁触犯以下错误**：

### 规则 1：严禁写死 `sceneId`
- 淘金币不仅仅有 `2141`，大量端外跳转和累计奖励挂在 `sceneId: 5365`；
- 双11覆盖 `8917`、`8912`、`100260` 等多个场景；
- **规范**：按 `action URL 正则提取` $\to$ `taskParams.sceneId` $\to$ `默认值` 动态继承。

### 规则 2：严禁因单个任务被拒清空全局 `ASAC`
- 过去曾出现 `if (errorCode == "request_auth_failed") AsacManager.invalidateAsac(...)`；
- 单个特定交互任务被拒属于该任务的业务特征，若清空全局 ASAC，会导致双11、淘金币后续全部正常任务全军覆没！只需 `Status.setFlagToday("reject::$did")` 当日跳过该任务即可。

### 规则 3：严禁直接拿静态配置当真实发奖（杜绝假成功）
- `queryItem` 里的 `displayMaxCount` 仅为活动定义的期望收益；
- `trigger` 结算响应往往异步入账，不一定附带 `rewards` 数组；
- **两段式日志规范**：提交时打印“结算已提交 (期望: X)”，若响应带确凿到账才打“入账确认: +X”，未即时吐出奖励对象的打“结算已确认，入账以明细为准”，**绝不虚增会话收益累计值**。

### 规则 4：严禁未达标提前调用 `award` 领奖
- 累计里程碑任务（如 89233、90900）包含多个 `subList` 档位；
- 领奖前必须校验当前进度：`times >= awardThreshold` 或 `reachLimit == true`；未达标档位严禁发起请求，否则会收到 `param_invalid` 或 `task_not_complete` 被服务端风控标记。

### 规则 5：严禁使用过于宽泛的交易过滤（防止误杀支付宝生态）
- 严禁写 `title.contains("支付")`！因为“去支付宝红包抢现金”、“逛支付宝会员频道”均含有“支付”二字；
- 过滤交易下单必须精准限定为：`title.contains("去支付") || title.contains("实付") || title.contains("支付1分钱")`。

### 规则 6：大类任务默认串行，可由用户主动选择并发
- 默认关闭并发：农场（FarmTask） $\to$ 双11（D11Task） $\to$ 淘金币（CoinTask）按固定顺序串行，切换间加 10~25 秒随机停顿；
- 用户主动开启并发后才按设置划分车道；车道内仍串行，不同车道可能同时运行。并发会增加请求密度；不得绕过开关自动开启，也不得改动任务请求协议。

### 规则 7：心跳与结算必须由 `withContext(NonCancellable)` 保护
- 严禁在心跳刚完成、尚未 trigger 结算时被协程超时取消打断，这会导致“做了浏览但没结账”，在服务端留下违规异常记录。

### 规则 8：端内复杂商品交互类任务识别跳过
- 对 `taskType == "task_jump"` 且 `actionType == "VISIT"` 且 `assetsMode == "PURCHASE"` 或描述包含“点击商品”的任务，纯接口无法模拟端内点击流，必须主动跳过以防被拒。

---

## 4. 日志系统与真机调试排查

- **真机日志存储路径**：
  `/storage/emulated/0/Android/media/com.taobao.taobao/TaotaoSign/log/`
  - `capture.log`：Mtop 网络抓包原始报文（开启 UI 设置中的【抓包(调接口)】时记录 100% 完整真实报文）。
  - `coin.log`：淘金币任务专属日志。
  - `d11.log`：双11活动专属日志。
  - `farm.log`：芭芭农场专属日志。
  - `record.log`：全局运行日志。
- **真机日志抓取命令**：
  ```bash
  adb shell "tail -n 100 /storage/emulated/0/Android/media/com.taobao.taobao/TaotaoSign/log/record.log"
  adb shell "tail -n 100 /storage/emulated/0/Android/media/com.taobao.taobao/TaotaoSign/log/capture.log"
  ```

---

## 5. 项目构建与验证命令

- **编译 Debug APK**：
  ```powershell
  Set-Location C:\tts2; .\gradlew.bat assembleDebug
  ```
- **安装至设备**：
  ```bash
  adb install -r C:\tts2\app\build\outputs\apk\debug\TaotaoSign-arm64-v8a-0.9.9-debug.apk
  ```
- **重启宿主测试**：
  ```bash
  adb shell "monkey -p com.taobao.taobao -c android.intent.category.LAUNCHER 1"
  ```
