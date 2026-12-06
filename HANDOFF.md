# HANDOFF 交接说明

最后更新：2026-12-06，对应提交 `2a3d8d7`（分支 `main-final`，与 `origin/main` 同步）。本文档面向接手维护的开发者或 AI Agent，配合仓库根 `AGENTS.md` 阅读；`AGENTS.md` 里的架构原则与避雷铁律优先于本文。

## 1. 工作区路径

| 用途 | 绝对路径 |
|---|---|
| 仓库根（Linux 环境） | `/workspace/projects/taotaosign` |
| 源代码 | `app/src/main/java/com/mangi/taotaosign/` |
| 资源与布局 | `app/src/main/res/`（`layout/` 为设置页 XML，`drawable/` 为标签与开关样式） |
| CI 配置 | `.github/workflows/build.yml` |
| 审计与历史诊断 | `diagnostics/FIX_REPORT.md`、`diagnostics/logs/`、`diagnostics/round-20261202-1115/` |
| 设备验证脚本（PowerShell，未纳入自动构建） | `test/verify-*.ps1` |
| 签到失败专题文档 | `12.3淘金币签到失败.md`（未提交） |
| 设置页设计稿 | `设置页面设计稿.png`（未提交） |
| 苹果 HIG 参考资料（只读，非技能） | `/workspace/apple-design-reference` |
| Android SDK | `/workspace/sdk`（`local.properties` 指向此处） |

设备侧数据目录：`/storage/emulated/0/Android/media/com.taobao.taobao/TaotaoSign/`

- `config/config_v2.json`：全局配置（`debugMode`、`sendHookData`、任务开关等）
- `log/`：`record.log`、`coin.log`、`farm.log`、`error.log`、`capture.log`，以及按日滚动文件 `*-2026-12-0X.0.log`
- `log/bak/`：滚动备份

## 2. 构建与验证

- Gradle 任务：`:app:assembleDebug`；`applicationId=com.mangi.taotaosign`，`versionName=0.9.9`，debug 产物带 `-debug` 后缀。多份构建版本号相同，**必须用提交号区分**。
- CI：推送到 `main` 触发 `.github/workflows/build.yml`，产物 artifact 名 `TaotaoSign-debug`，内含 `TaotaoSign-arm64-v8a-0.9.9-debug.apk`，保留 14 天。
- 本机 ARM64 环境无法运行 x86_64 `aapt2`，**本地完整构建不可用**；本地只能做 `git diff --check`、XML 解析与 Kotlin 单文件编译校验。真机构建请走 CI。
- 安装：取 CI artifact 后 `pm install -r`，再用 `pm path` 与 `cmp` 逐字节比对，确认安装的是对应提交。
- 模块代码改动需**重启淘宝**才生效；仅覆盖安装不足以验证 hook 行为。

## 3. 当前状态

- 源码已推送至 `origin/main`，工作区干净（除下列两处未提交文件）。
- 已安装并逐字节验证的最新提交为 `f92caee`（2026-12-04）。之后的 `24683ad`、`cb4c2ea`、`9e96c68`、`2a3d8d7` 仅通过 CI，**未安装、未真机验证**。
- 未提交文件：
  - `12.3淘金币签到失败.md`：12 月 3 日签到问题的时间线、证据边界与修复方案。
  - `设置页面设计稿.png`：设置页三屏设计图；生成用的一次性 Python/PIL 命令未存入仓库。

## 4. 已知未解决问题（按优先级）

1. **淘金币签到无业务结果。** `mtop.coingame.collect.reward` 返回 `SUCCESS::调用成功` 但业务数据为空，代码保留待核实标记，后续轮次不再重发；12-06 三轮均如此。修复方案见 `12.3淘金币签到失败.md`：命中待核实记录时只读核对当日签到明细，匹配则记为已到账并解除标记。
2. **淘金币 `task2` 连续空响应。** 12-06 三轮中 `task2` 与备用查询全部返回空内容，任务列表与累计奖励复查均失败。尚未定位是网关、会话还是请求参数问题。
3. **心跳失败与熔断。** 心跳失败会写当日拒绝标记，可能整天跳过该任务；网络错误与业务失败曾混计，`18ef07c` 已修 RPC 错误码传递，但真机未复验。
4. **日志查看器性能。** 实时追加时按分类或搜索会全量重扫，长日志下切换与滚动可能卡顿。
5. **抓包覆盖面。** 已能落盘（实测 192 请求 / 36 响应），但响应去重键仅取「接口名 + 字节数 + 前 30 字节」，150 毫秒内易误判；日志页现已显示文件内请求与响应计数。
6. **双11** 已默认关闭，10—11 月活动期外跳过；近期修复未在活动期真机验证。

## 5. 近期关键提交

| 提交 | 内容 |
|---|---|
| `2a3d8d7` | 设置页标签主题色回退到可解析属性 |
| `cb4c2ea` | 设置页分组间距、标签强调、52dp 行高 |
| `24683ad` | 日志页显示抓包文件内请求与响应计数 |
| `6d012a7` | 设置项改名与说明、抓包结果计数 |
| `f92caee` | 双11回包未确认时不生成任务快照（当前已安装版本） |
| `a9ad94f` | 双11手动运行尊重重载配置、受保护场景计为跳过 |
| `be8c980` | 双11错误日志去重、无操作时判为跳过 |
| `17fb849` | 双11时间窗限制（10—11 月） |
| `18ef07c` | 保留 RPC 失败原因、修复日志增量索引漏行 |

## 6. 接手注意

- 不要提交或外泄 `origin` URL 中的凭据；日志可能含账号、昵称与位置，对外发布前须脱敏。
- 写操作（`trigger`、`award`、`collect.reward`）失败不得盲目重发；`PendingSettlementJournal` 以「当日 + 账号 + 场景 + 任务」为键防重。
- 重置全局设置会重写 `config_v2.json`，但保留账号 `status.json`、旧配置副本与待核实记录。
- 修改任务准入或调度规则前，先读 `AGENTS.md` 的网关链路与铁律章节。
