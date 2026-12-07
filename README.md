# 主观题（Subjective Quiz）

> 面向**主观题刷题**与**教材知识点图谱积累**的离线优先 Android 原生应用（Kotlin + Jetpack Compose Material 3，当前版本 **v2.11.0 / 392**，arm64 安装包仅 **14.2 MB**）。

- **完全离线优先**：内置原生 SQLite（WAL + FTS5 全文索引）与离线 LaTeX 数学公式渲染，零账号、零广告、零云端强依赖；AI 知识匹配与描述查找仅在用户主动配置自有 API Key 后启用。
- **下载安装**：前往仓库右侧 **Releases** 页面下载最新 `主观题-v*.apk`（支持 Android 8.0+ / `arm64-v8a`）。

## 核心能力

- **基础科目与综合科目**：基础科目下题库分为「分章部分」与「综合部分」，与知识库共享「章节 → 小节」目录；综合科目可跨科目引用一个或多个基础科目的知识库，并维护独立的综合题库（适配考研数学 / 408 / 专业课综合等场景）。
- **内置例题题库**：每个小节自动内置置顶的琥珀色「例题」题库（随小节级联删除）。支持从知识点直接录入例题，或将已有题目一键复制为指定知识点的例题并双向绑定。
- **多块混排与文档扫描**：题面、参考答案与知识点均支持多内容块混排（Markdown / LaTeX 数学公式 / 本地扫描与原图），内置 OpenCV + DocShot 透视裁剪与增强管线，保留原图与无损扫描 PNG，支持原图分块无损缩放查看与切屏现场恢复。
- **前置知识点 DAG 图谱**：支持跨小节多层级前置知识点录入与有向无环图（DAG）防成环校验；标题与正文均支持 Markdown 与数学公式渲染（完整保留 `<int>`、`<stdio.h>` 等尖括号文本）。所有知识入口默认以阅读模式呈现，防误触。
- **一步原子级联删除**：支持对题目、题库、小节、章节、基础科目与综合科目执行原子级联删除。删除前展示精确影响清单，大范围删除启用勾选防误触确认，提交后自动清理无引用孤立图片并完整保留历史学习打卡。
- **刷题、复习与触感交互**：支持范围练习（随机／顺序／每小节随机抽题）、按知识点练习、普通与无尽知识复习、错题本、题目与知识收藏、题／知双维度学习热力图；适配 Android 线性马达分级震动反馈与物理弹簧动效（自动尊重系统「移除动画」与低内存降级）。
- **整库离线备份（v13）**：单份 ZIP 覆盖正式数据、原图与扫描件、草稿、练习与复习进度、打卡记录和主题外观（不含 AI 密钥与缓存），恢复前完整校验并原子提交。

## 文档索引

- [文档总览](docs/README.md)
- [用户使用说明](docs/user-guide.md)
- [开发、测试与构建](docs/development.md)
- [仓库目录结构](docs/repository-layout.md)
- [更新日志](CHANGELOG.md)
- [参与贡献](CONTRIBUTING.md)
- [第三方许可证与来源说明](THIRD_PARTY_NOTICES.md)

## 快速构建与测试

环境要求：JDK 17+、Android SDK Platform 34、Build-Tools 34.0.0。

```powershell
# 运行全部 JVM 单元测试
./scripts/build.ps1 -UnitTests

# 构建隔离 QA 包并运行单元测试与仪器测试打包
./scripts/build.ps1 -Qa -UnitTests -InstrumentationApk

# 运行单元测试并构建 arm64-v8a 正式安装包（输出至 .artifacts/releases/<version>/）
./scripts/build.ps1 -Release -UnitTests

# 依赖已缓存在本机时可加 -Offline
./scripts/build.ps1 -Release -UnitTests -Offline
```

在 Windows 中文路径下运行构建与单元测试时，请统一通过 `./scripts/build.ps1` 执行（脚本会自动创建临时盘符别名并在结束后释放，避免 Gradle 测试进程类路径异常）。

正式包名为 `com.yiqiu.subjectivequiz`，设备仪器测试严格使用隔离包名 `com.yiqiu.subjectivequiz.qa`，不会触及正式应用数据。

## 开源协议与致谢

本项目基于 **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)** 开源。

- 致谢 [Shiroha Quiz](https://github.com/reiqr/shiroha-quiz)（GPL-3.0）：本项目早期结构源自该仓库，后围绕主观题刷题与教材知识点图谱进行了大幅重构与独立演进。
- 致谢 [DocShot](https://github.com/Artemarius/DocShot)、[OpenCV](https://opencv.org/)、[Markwon](https://github.com/noties/Markwon)、[JLaTeXMath Android](https://github.com/noties/jlatexmath-android) 与 [openai-kotlin](https://github.com/aallam/openai-kotlin) 等优秀开源项目（详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)）。
