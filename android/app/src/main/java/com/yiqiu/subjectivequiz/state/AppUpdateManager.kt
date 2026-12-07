package com.yiqiu.subjectivequiz.state

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.yiqiu.subjectivequiz.BuildConfig
import com.yiqiu.subjectivequiz.model.AppVersionComparator
import com.yiqiu.subjectivequiz.model.GitHubReleaseParser
import com.yiqiu.subjectivequiz.model.ReleaseInfo
import com.yiqiu.subjectivequiz.model.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object AppUpdateManager {
    const val GITHUB_OWNER = "lbcs932077"
    const val GITHUB_REPO = "subjective_quiz"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val METADATA_READ_TIMEOUT_MS = 15_000
    private const val DOWNLOAD_READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5

    private fun userAgent(): String = "SubjectiveQuiz/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.SDK_INT})"

    private fun openHttpsConnection(
        rawUrl: String,
        accept: String,
        readTimeoutMs: Int
    ): HttpURLConnection {
        var currentUrl = rawUrl
        var redirects = 0
        while (true) {
            require(currentUrl.startsWith("https://")) { "仅支持 HTTPS 安全下载链接" }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
                setRequestProperty("User-Agent", userAgent())
                setRequestProperty("Accept", accept)
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")?.trim()
                conn.disconnect()
                if (location.isNullOrBlank() || ++redirects > MAX_REDIRECTS) {
                    error("下载重定向次数过多")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                continue
            }
            return conn
        }
    }

    suspend fun checkLatestRelease(currentVersion: String = BuildConfig.VERSION_NAME): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                conn = openHttpsConnection(
                    LATEST_RELEASE_API,
                    accept = "application/vnd.github+json",
                    readTimeoutMs = METADATA_READ_TIMEOUT_MS
                )
                val code = conn.responseCode
                if (code == 404) return@withContext UpdateCheckResult.UpToDate(currentVersion)
                if (code == 403 || code == 429) {
                    return@withContext UpdateCheckResult.Failed("GitHub 接口访问频率受限，请稍后再试")
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Failed("检查更新失败（HTTP $code）")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val release = GitHubReleaseParser.parseLatest(body)
                    ?: return@withContext UpdateCheckResult.UpToDate(currentVersion)
                if (AppVersionComparator.isNewer(release.versionName, currentVersion)) {
                    UpdateCheckResult.UpdateAvailable(release)
                } else {
                    UpdateCheckResult.UpToDate(currentVersion)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = when (e) {
                    is java.net.UnknownHostException -> "无法连接 GitHub，请检查网络"
                    is java.net.SocketTimeoutException -> "连接 GitHub 超时，请稍后重试"
                    else -> "检查更新失败：${e.message ?: "网络异常"}"
                }
                UpdateCheckResult.Failed(msg)
            } finally {
                conn?.disconnect()
            }
        }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val url = release.apkDownloadUrl ?: error("该版本未提供 APK 安装包")
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean up older downloaded APKs before fetching the new release.
        updatesDir.listFiles()?.forEach { old -> runCatching { old.delete() } }

        val safeVersion = release.versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val targetFile = File(updatesDir, "subjective-quiz-v$safeVersion.apk")
        val partFile = File(updatesDir, "subjective-quiz-v$safeVersion.apk.part")

        var conn: HttpURLConnection? = null
        try {
            conn = openHttpsConnection(
                url,
                accept = "application/octet-stream",
                readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS
            )
            val code = conn.responseCode
            if (code !in 200..299) error("下载失败（HTTP $code）")
            val contentLength = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            var downloaded = 0L
            var lastEmit = 0L
            onProgress(0L, contentLength)
            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 80L || (contentLength > 0 && downloaded >= contentLength)) {
                            lastEmit = now
                            onProgress(downloaded, contentLength)
                        }
                    }
                    output.flush()
                }
            }
            require(partFile.length() > 1024L && hasZipMagic(partFile)) { "下载的安装包不完整，请重试" }
            if (targetFile.exists()) targetFile.delete()
            check(partFile.renameTo(targetFile)) { "保存安装包失败，请重试" }
            onProgress(downloaded, if (contentLength > 0L) contentLength else downloaded)
            targetFile
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            throw e
        } finally {
            conn?.disconnect()
        }
    }

    private fun hasZipMagic(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val header = ByteArray(4)
            input.read(header) == 4 &&
                header[0] == 0x50.toByte() &&
                header[1] == 0x4B.toByte() &&
                header[2] == 0x03.toByte() &&
                header[3] == 0x04.toByte()
        }
    }.getOrDefault(false)

    fun canRequestPackageInstalls(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun createUnknownSourcesIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    fun installApk(context: Context, apkFile: File): Result<Unit> = runCatching {
        require(apkFile.isFile) { "安装包不存在，请重新下载" }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    fun openReleaseInBrowser(context: Context, url: String) {
        val target = url.ifBlank { RELEASES_PAGE_URL }
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
