package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.BuildConfig
import com.yiqiu.subjectivequiz.model.GitHubReleaseParser
import com.yiqiu.subjectivequiz.model.ReleaseInfo
import com.yiqiu.subjectivequiz.state.AppUpdateManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

@Composable
internal fun AppUpdateDialog(
    release: ReleaseInfo,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    var downloading by remember { mutableStateOf(false) }
    var downloadedBytes by remember { mutableLongStateOf(0L) }
    var totalBytes by remember { mutableLongStateOf(release.apkSizeBytes) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf("") }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    fun triggerInstall(file: File) {
        AppUpdateManager.installApk(context, file).onFailure {
            error = "无法拉起系统安装器：${it.message ?: "请检查安装权限"}"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val file = downloadedApk
        if (file != null && file.isFile) {
            if (AppUpdateManager.canRequestPackageInstalls(context)) {
                error = ""
                triggerInstall(file)
            } else {
                error = "请先在系统设置中允许本应用安装未知应用"
            }
        }
    }

    fun installOrRequestPermission(file: File) {
        if (AppUpdateManager.canRequestPackageInstalls(context)) {
            triggerInstall(file)
        } else {
            runCatching { permissionLauncher.launch(AppUpdateManager.createUnknownSourcesIntent(context)) }
                .onFailure { error = "无法打开安装权限设置，请在系统设置中手动允许安装未知应用" }
        }
    }

    fun startDownload() {
        if (downloading) return
        val existing = downloadedApk
        if (existing != null && existing.isFile) {
            installOrRequestPermission(existing)
            return
        }
        error = ""
        downloading = true
        downloadedBytes = 0L
        totalBytes = release.apkSizeBytes
        downloadJob = scope.launch {
            try {
                val apk = AppUpdateManager.downloadApk(context, release) { done, total ->
                    downloadedBytes = done
                    if (total > 0L) totalBytes = total
                }
                downloadedApk = apk
                downloading = false
                installOrRequestPermission(apk)
            } catch (e: CancellationException) {
                downloading = false
            } catch (e: Exception) {
                downloading = false
                error = e.message ?: "下载失败，请重试或前往 GitHub 页面下载"
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { downloadJob?.cancel() }
    }

    val sizeLabel = GitHubReleaseParser.formatSize(release.apkSizeBytes)
    ComfortAlertDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        icon = { Icon(Icons.Default.NewReleases, null, tint = scheme.primary) },
        title = { Text("发现新版本 ${release.tagName}") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.primaryContainer.copy(alpha = .52f),
                    border = BorderStroke(.8.dp, scheme.primary.copy(alpha = .18f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "v${BuildConfig.VERSION_NAME} → v${release.versionName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (sizeLabel.isNotEmpty()) {
                            Text(
                                sizeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onPrimaryContainer.copy(alpha = .82f)
                            )
                        }
                    }
                }
                if (release.notes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerHigh.copy(alpha = .75f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            release.notes,
                            Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurface
                        )
                    }
                } else {
                    Text(
                        "GitHub 已发布新版安装包，建议更新以获取最新修复与改进。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                AnimatedVisibility(visible = downloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val fraction = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
                        if (fraction != null) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                            Text(
                                "正在下载… ${(fraction * 100).toInt()}%（${GitHubReleaseParser.formatSize(downloadedBytes)} / ${GitHubReleaseParser.formatSize(totalBytes)}）",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.primary
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                            Text(
                                "正在下载… ${GitHubReleaseParser.formatSize(downloadedBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.primary
                            )
                        }
                    }
                }
                if (downloadedApk != null && !downloading) {
                    Text(
                        "安装包已下载完成，点击下方按钮立即安装。",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary
                    )
                }
                if (error.isNotBlank()) {
                    Text(error, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                }
                if (release.htmlUrl.isNotBlank()) {
                    AppTextButton(
                        onClick = { AppUpdateManager.openReleaseInBrowser(context, release.htmlUrl) },
                        enabled = !downloading,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.OpenInBrowser, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("在浏览器打开 GitHub 发布页", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        },
        confirmButton = {
            if (release.apkDownloadUrl != null) {
                AppButton(
                    enabled = !downloading,
                    onClick = ::startDownload,
                    shape = AppButtonStyle.pillShape
                ) {
                    Icon(
                        if (downloadedApk != null) Icons.Default.InstallMobile else Icons.Default.Download,
                        null,
                        Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (downloadedApk != null) "立即安装" else "下载并安装")
                }
            } else {
                AppButton(
                    onClick = { AppUpdateManager.openReleaseInBrowser(context, release.htmlUrl); onDismiss() },
                    shape = AppButtonStyle.pillShape
                ) {
                    Text("前往下载")
                }
            }
        },
        dismissButton = {
            AppTextButton(
                onClick = {
                    if (downloading) {
                        downloadJob?.cancel()
                        downloading = false
                    } else {
                        onDismiss()
                    }
                }
            ) {
                Text(if (downloading) "取消下载" else "暂不更新")
            }
        }
    )
}
