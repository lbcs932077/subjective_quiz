# 参与主观题开发

当前主线只有 Android 应用。请先阅读 [开发文档](docs/development.md)。

## 问题反馈

提供应用版本、Android 版本、设备型号、操作步骤、预期与实际结果，并附必要截图。涉及备份或学习内容时，先去除个人信息，不在公开 Issue 上传私人整库备份或服务密钥。

## 修改规则

- 正式代码放在 `android/app/src/main/java`，保持现有包名和功能边界。
- 单元测试放在 `android/app/src/test/java`，设备测试放在 `android/app/src/androidTest/java`。
- 行为变化执行相关测试；设备测试使用 `.qa` 隔离包及假 AI，不调用收费模型。
- 修改存储、迁移或备份时验证失败保护、旧版本兼容和图片／引用完整性。
- 文档写在 `docs/`，通用脚本写在 `scripts/`；遵循 `.editorconfig`。
- 不提交 APK、构建输出、模拟器磁盘、私有样本、密钥和本机 SDK 路径。
- 第三方依赖新增或升级时同步更新 `THIRD_PARTY_NOTICES.md` 和许可证原文。

更新说明使用项目名“主观题”；版本历史放在 `CHANGELOG.md`。不要重新添加不参与当前构建的 Web 工程或旧源码副本。
