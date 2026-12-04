# 主观题开发、测试与构建指南

## 1. 环境要求

- **JDK**：17 或更高版本（Gradle Wrapper 8.7）。
- **Android SDK**：`platforms;android-34`、`build-tools;34.0.0`、`platform-tools`。
- **本地配置**：通过环境变量 `ANDROID_HOME` 或未提交的 `android/local.properties` 指定 SDK 路径。
- **脚本运行时**：Windows 下推荐 PowerShell 7（执行 `scripts/*.ps1`）；Python 3 仅依赖标准库（执行 `scripts/test_android.py`）。

## 2. 常用构建命令

在仓库根目录执行（Windows 中文目录必须通过 `scripts/build.ps1` 运行，脚本会临时创建盘符别名并在结束后自动释放，避免 Gradle 单元测试类加载异常）：

```powershell
# 1. 运行全部 JVM 单元测试
./scripts/build.ps1 -UnitTests

# 2. 构建隔离 QA 包、运行单元测试并构建仪器测试 APK
./scripts/build.ps1 -Qa -UnitTests -InstrumentationApk

# 3. 依赖已缓存在本机时可加 -Offline
./scripts/build.ps1 -Qa -UnitTests -InstrumentationApk -Offline

# 4. 仅检查路径与命令参数，不实际执行构建
./scripts/build.ps1 -DryRun

# 5. 清理构建输出与临时日志（先 -WhatIf 预览）
./scripts/clean.ps1 -WhatIf
./scripts/clean.ps1
```

可选参数 `-JdkHome`、`-AndroidSdk` 用于覆盖本机默认路径。`.local-build/`（若存在）仅作为本机离线 Maven / `aapt2` 辅助缓存，不属于共享必需源码。

## 3. 测试体系

### JVM 单元测试（`android/app/src/test/java`）
覆盖数据模型、编解码、级联删除计划、公式与 Markdown 预处理、抽题算法、前置知识 DAG 校验、主题对比度等核心纯逻辑，通过 `./scripts/build.ps1 -UnitTests` 执行。

### 隔离设备仪器测试（`android/app/src/androidTest/java`）
聚焦真实 Android 运行时、持久化事务、备份恢复、图片处理、主题对比度与关键 UI 交互（如 Markdown 标题与公式渲染、目录层次、例题流、知识复习滑动与公式横滑）。

执行前先构建 `-Qa -InstrumentationApk`，然后显式指定模拟器序列号运行：

```powershell
python scripts/test_android.py --serial <emulator-serial> --sdk "$env:ANDROID_HOME"

# 仅运行指定测试类或方法
python scripts/test_android.py --serial <emulator-serial> --sdk "$env:ANDROID_HOME" `
  --class com.yiqiu.subjectivequiz.ui.TitleMarkdownRenderingTest,com.yiqiu.subjectivequiz.state.CatalogV12RepositoryTest
```

测试脚本安全约束：
- 强制校验 APK 包名为隔离测试包 `com.yiqiu.subjectivequiz.qa`，绝不触碰正式包 `com.yiqiu.subjectivequiz`。
- 必须显式传入 `--serial`，不自动挑设备，不触发收费外部 AI 请求。

## 4. 源码架构概览

主工程位于 `android/app/src/main/java/`：

- **`com.yiqiu.subjectivequiz.model`**：核心领域模型与编解码，包含 `CatalogModels`、`DeleteCatalog`（级联删除目标与影响模型）、`KnowledgeModels`、`KnowledgePrerequisites`（DAG 校验）、`PracticeSampling`、`MarkdownModels`、`ThemeModels`、`BackupModels`。
- **`com.yiqiu.subjectivequiz.state`**：
  - `QuizDatabaseStore`：基于原生 SQLite（`subjective_quiz_v13.db`，WAL 日志模式 + FTS5 全文检索索引）的持久化引擎，首次启动自动无损迁移旧版 `subjective_quiz_native_v13` SharedPreferences 数据；非关键写入走独立单线程 IO 队列。
  - `QuizRepository`：响应式 Compose 状态源与目录门面，按领域委托给 `QuizCascadeDelete`（一步原子级联删除与孤立图片回收）、`QuizBackupManager`（v13 ZIP 导出校验与原子恢复）、`QuizPracticeManager`（练习会话、错题本、收藏与打卡）及 `QuizCodecHelpers`。
  - `KnowledgeDraftStore`：多层前置知识草稿栈、返回栈与级联裁剪（`planCascadePrune` / `applyCascadePrune`）。
  - `AiService`：可选 AI 匹配与描述查找。
- **`com.yiqiu.subjectivequiz.ui`**：
  - 设计系统、触感与动效：`AppTheme`（`LocalDarkTheme`、`LocalEffects`、`AppMotion` 物理弹簧体系、`PageTransition`、`PageEntrance`）、`AppHaptics`（API 26–34+ 分级线性马达触感引擎）、`AppButtons`（主／柔和／描边／文字／危险／图标按钮分级）、`AppCards`、`AppTopBar`、`LiquidGlass`、`KnowledgeSheet`、`UiDialogs`（含 `CascadeDeleteDialog`）。
  - Markdown 与公式渲染：`MarkdownDocument`（全局 `texMutex` 串行保护 `JLatexMath` 渲染、有界样式缓存与 `<tag>` 文本保护）、`TitleMarkdownRendering`（`KnowledgeTitleTextView` 安全复用与窗口挂载恢复）、`MarkdownViews`。
  - 业务界面：`QuizApp`、`HomeScreen`、`BankScreens`、`SubjectUi`、`KnowledgeDirectory`、`KnowledgeScreens`、`KnowledgeLearningScreens`、`KnowledgeWorkflow`、`NoteScreen`、`QuestionEditorScreen`、`StudyScreens`、`LibraryScreens`、`ProfileScreen`、`SettingsScreen`、`DataScreens`、`OriginalImageViewer`、`ScanScreen`。
- **`com.yiqiu.subjectivequiz.image` & `com.docshot`**：原图保留、局部自适应扫描滤波与透视裁剪。

## 5. 签名、发布与 CI

- 应用 ID（`com.yiqiu.subjectivequiz`）、版本号与输出包名配置在 `android/app/build.gradle.kts`；导出 release APK 自动命名为 `主观题-v<versionName>.apk`。
- Release 签名读取未提交的 `android/keystore.properties`；严禁将 keystore 或密钥提交到仓库。
- GitHub Actions（`.github/workflows/android.yml`）在每次推送与 PR 时运行 `:app:testDebugUnitTest`、`:app:assembleDebug` 和 `:app:assembleDebugAndroidTest -PisolatedQa`。
