# 主观题仓库目录结构

本项目以 Android 原生工程为唯一主线，应用包名 `com.yiqiu.subjectivequiz`（隔离 QA 包名 `com.yiqiu.subjectivequiz.qa`）。

| 路径 | 职责说明 | 是否纳入版本控制 |
| --- | --- | --- |
| `android/` | Android 应用源码、资源、Gradle Wrapper、JVM 单元测试与核心仪器测试 | 是（排除 `build/`、`local.properties`、`keystore.properties`） |
| `docs/` | 使用说明、开发指南与目录规则文档 | 是 |
| `scripts/` | 通用构建脚本（`build.ps1`）、清理脚本（`clean.ps1`）、Gradle 离线初始化与隔离仪器测试脚本（`test_android.py`、`qa_runtime.py`） | 是 |
| `third-party/licenses/` | 实际引入的第三方开源依赖许可证原文 | 是 |
| `.github/` | GitHub Actions CI 工作流与 Issue 模板 | 是 |
| `.artifacts/` | 构建时产生的 QA APK、发布包、日志与本地验证输出（可随时清理） | 否 |
| `.local-build/` | 本机离线 Maven / `aapt2` 辅助缓存（非必需） | 否 |

## Android 源码目录约定

- `android/app/src/main/java`：生产代码（`com.yiqiu.subjectivequiz.*` 与 `com.docshot.*`）。
- `android/app/src/test/java`：纯 JVM 单元测试（不依赖设备）。
- `android/app/src/androidTest/java`：面向 `.qa` 隔离包的核心 Android 仪器测试与必要测试夹具（`V12Fixtures.kt`、`assets/microseconds205.md`）。

使用 `./scripts/clean.ps1` 可一键清理编译中间文件与临时日志；个人整库备份与签名证书不应放置在仓库目录中。
