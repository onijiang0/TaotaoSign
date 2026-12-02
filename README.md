# 桃桃签 · TaotaoSign

桃桃签是一个基于 LSPosed / Xposed 的 Android 任务与签到模块，提供任务调度、手动执行、状态记录、活动进度查看和日志诊断功能。

本仓库基于本地 `tts2-main` 工程发布，并继续维护后续改动。应用版本为 `0.9.9`，版本代码为 `3850`。

## 主要功能

- 农场、金币和季节活动任务管理。
- 自动调度与手动选择任务，记录当日执行状态。
- 活动进度、待确认结算和异常原因查看。
- 模块激活状态、设置导入导出和日志管理。
- 可配置的 AI 答题接口。

## 环境要求

- Android 8.0（API 26）及以上，`arm64-v8a` 设备。
- 支持的 LSPosed / Xposed 环境，并按模块要求启用宿主作用域。
- 构建使用 JDK 17、Android SDK 36 和仓库内的 Gradle Wrapper。
- 首次构建需要网络连接以下载 Gradle 和项目依赖。

运行能力取决于设备环境、宿主版本及活动接口状态。

## 构建

在项目根目录执行。Android SDK 路径通过 `ANDROID_HOME` 或本地 `local.properties` 配置，`local.properties` 不提交到仓库。

Windows：

```powershell
.\gradlew.bat :app:assembleDebug
```

Linux / macOS：

```bash
./gradlew :app:assembleDebug
```

APK 输出位置：

```text
app/build/outputs/apk/debug/TaotaoSign-arm64-v8a-0.9.9-debug.apk
```

运行单元测试：

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

## GitHub Actions 构建

构建流程位于 [`.github/workflows/build.yml`](.github/workflows/build.yml)，在推送到 `main`、向 `main` 提交 Pull Request 时运行，也支持手动触发。

1. 打开仓库的 **Actions → Build APK**。
2. 需要手动构建时，点击 **Run workflow**，选择分支后运行。
3. 打开对应运行记录，等待 `build` 任务完成。
4. 成功后在页面的 **Artifacts** 中下载 `TaotaoSign-debug`，解压即可得到 Debug APK，产物保留 14 天。
5. 失败时查看失败步骤；编译步骤的完整日志和报告会保存为 `build-reports`，保留 7 天。

CI 使用 Ubuntu 24.04 x86_64、Temurin JDK 21、Android SDK 36 和 Build Tools 36.0.0，代码的 JVM 编译目标仍为 17。SDK 安装明确指定所需包，避免安装已下架的 `tools`。`CI=true` 使用工程已有的 CI 构建开关。

## 目录

```text
app/src/main/       应用源码、资源与模块入口
app/src/test/       单元测试
app/libs/           构建需要的本地依赖
app/build.gradle.kts 应用构建配置
gradle/             版本目录与 Gradle Wrapper
test/               已有回归检查和设备检查脚本
AGENTS.md           开发维护约定
CODE_AUDIT.md       2026-10-22 的历史审计记录
```

`test/` 中带 `device` 的脚本需要连接设备；运行前请阅读脚本要求。历史审计记录仅供追溯，当前行为以源码和实际测试结果为准。

工程包含构建文件、应用源码、资源、依赖和已有测试；本机 SDK 配置、构建缓存和签名私钥不提交到仓库。`diagnostics/` 保存已有的诊断报告和脱敏日志。

## 来源与许可证

本工程在 [Sesame-AG](https://github.com/aoguai/Sesame-AG) 的基础上进行适配和开发，保留源码中的原始版权声明与 [GNU Affero General Public License v3.0](LICENSE)。随项目提供的第三方依赖仍适用各自的许可证。
