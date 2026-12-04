# 主观题 Android 工程

在 Android Studio 中打开此目录，或使用仓库根目录的 `scripts/build.ps1`。

- 正式代码：`app/src/main/java`
- 单元测试：`app/src/test/java`
- 仪器测试：`app/src/androidTest/java`
- 资源／Manifest：`app/src/main/res`、`app/src/main/AndroidManifest.xml`

Gradle 工程名为“主观题”，应用包名仍是 `com.yiqiu.subjectivequiz`。添加 `-PisolatedQa` 构建时包名为 `com.yiqiu.subjectivequiz.qa`。

```powershell
./gradlew.bat :app:testDebugUnitTest :app:assembleDebug --no-daemon
./gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest -PisolatedQa --no-daemon
```

环境、签名、设备验证和私有复现样本规则见 [开发文档](../docs/development.md)。
