package com.usefulnote.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdateCheckResult(
    val hasUpdate: Boolean = false,
    val currentVersionCode: Long = 1L,
    val currentVersionName: String = "1.0.1",
    val latestVersionCode: Long = 0L,
    val latestVersionName: String = "",
    val apkAssetApiUrl: String = "",
    val apkBrowserUrl: String = "",
    val releaseNotes: String = "",
    val needsAuth: Boolean = false,
    val errorMessage: String? = null
)

sealed class InstallIntentResult {
    data class LaunchInstaller(val intent: Intent) : InstallIntentResult()
    data class RequestInstallPermission(val intent: Intent) : InstallIntentResult()
    data class Error(val message: String) : InstallIntentResult()
}

/**
 * In-app self-updater backed by GitHub Releases (`tadanokitsune/useful-note`, tag `latest`).
 * Supports both Public repos (zero config) and Private repos (with a user-provided read-only PAT).
 */
class AppUpdateManager(private val context: Context) {

    companion object {
        const val REPO_OWNER = "tadanokitsune"
        const val REPO_NAME = "useful-note"
        const val RELEASES_PAGE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"
        private const val RELEASE_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/tags/latest"
    }

    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { mkdirs() }

    @Suppress("DEPRECATION")
    fun currentVersionCode(): Long {
        return runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        }.getOrDefault(1L)
    }

    fun currentVersionName(): String {
        return runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.1"
        }.getOrDefault("1.0.1")
    }

    suspend fun checkForUpdate(githubToken: String = ""): UpdateCheckResult = withContext(Dispatchers.IO) {
        val curCode = currentVersionCode()
        val curName = currentVersionName()
        val trimmedToken = githubToken.trim()

        runCatching {
            val conn = (URL(RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "UsefulNote-Android")
                if (trimmedToken.isNotEmpty()) {
                    setRequestProperty("Authorization", "Bearer $trimmedToken")
                }
            }
            try {
                val code = conn.responseCode
                if (code == 401 || code == 403 || code == 404) {
                    val hint = if (trimmedToken.isEmpty()) {
                        "プライベートリポジトリのため、下にGitHubトークン（読み取り専用）を入力するか、リポジトリをPublicにするとアプリ内更新が使えます。"
                    } else {
                        "GitHubトークンの権限または期限を確認してください（HTTP $code）。"
                    }
                    return@withContext UpdateCheckResult(
                        currentVersionCode = curCode,
                        currentVersionName = curName,
                        needsAuth = true,
                        errorMessage = hint
                    )
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult(
                        currentVersionCode = curCode,
                        currentVersionName = curName,
                        errorMessage = "更新確認に失敗しました（HTTP $code）"
                    )
                }

                val bodyStr = conn.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(bodyStr)
                val releaseTitle = root.optString("name", "")
                val releaseNotes = root.optString("body", "")

                // Parse VERSION_CODE:<n> from release notes or v1.0.<n> from title
                val codeFromNotes = Regex("""VERSION_CODE:(\d+)""").find(releaseNotes)?.groupValues?.get(1)?.toLongOrNull()
                val codeFromTitle = Regex("""v1\.0\.(\d+)""").find(releaseTitle)?.groupValues?.get(1)?.toLongOrNull()
                val latestCode = codeFromNotes ?: codeFromTitle ?: 0L
                val latestName = if (latestCode > 0L) "1.0.$latestCode" else releaseTitle.ifBlank { "latest" }

                var apkApiUrl = ""
                var apkBrowserUrl = ""
                val assets = root.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        val name = a.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkApiUrl = a.optString("url", "")
                            apkBrowserUrl = a.optString("browser_download_url", "")
                            break
                        }
                    }
                }

                if (apkApiUrl.isEmpty() && apkBrowserUrl.isEmpty()) {
                    return@withContext UpdateCheckResult(
                        currentVersionCode = curCode,
                        currentVersionName = curName,
                        errorMessage = "リリース内にAPKが見つかりませんでした"
                    )
                }

                val hasUpdate = latestCode == 0L || latestCode > curCode
                UpdateCheckResult(
                    hasUpdate = hasUpdate,
                    currentVersionCode = curCode,
                    currentVersionName = curName,
                    latestVersionCode = latestCode,
                    latestVersionName = latestName,
                    apkAssetApiUrl = apkApiUrl,
                    apkBrowserUrl = apkBrowserUrl,
                    releaseNotes = releaseNotes
                )
            } finally {
                conn.disconnect()
            }
        }.getOrElse { e ->
            UpdateCheckResult(
                currentVersionCode = curCode,
                currentVersionName = curName,
                errorMessage = "通信エラー: ${e.localizedMessage ?: "接続できません"}"
            )
        }
    }

    suspend fun downloadApk(
        info: UpdateCheckResult,
        githubToken: String = "",
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmedToken = githubToken.trim()
            val outFile = File(updatesDir, "UsefulNote-update.apk")
            val tmpFile = File(updatesDir, "UsefulNote-update.apk.tmp")
            if (tmpFile.exists()) tmpFile.delete()

            // For private repos with token, hit the GitHub API asset endpoint and follow 302 redirect
            // WITHOUT forwarding the Authorization header to the signed storage URL.
            val downloadUrl: String
            val useAuthOnDirect: Boolean
            if (trimmedToken.isNotEmpty() && info.apkAssetApiUrl.isNotEmpty()) {
                val initConn = (URL(info.apkAssetApiUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("User-Agent", "UsefulNote-Android")
                    setRequestProperty("Authorization", "Bearer $trimmedToken")
                }
                val resp = initConn.responseCode
                val loc = initConn.getHeaderField("Location")
                initConn.disconnect()
                if (resp in 300..399 && !loc.isNullOrBlank()) {
                    downloadUrl = loc
                    useAuthOnDirect = false
                } else if (resp in 200..299) {
                    downloadUrl = info.apkAssetApiUrl
                    useAuthOnDirect = true
                } else {
                    error("APKダウンロード開始に失敗しました（HTTP $resp）")
                }
            } else {
                downloadUrl = info.apkBrowserUrl.ifBlank { info.apkAssetApiUrl }
                useAuthOnDirect = false
            }

            val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "UsefulNote-Android")
                if (useAuthOnDirect && trimmedToken.isNotEmpty()) {
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("Authorization", "Bearer $trimmedToken")
                }
            }

            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("APKのダウンロードに失敗しました（HTTP $code）")
                }
                val totalBytes = conn.contentLengthLong
                var downloaded = 0L
                val buf = ByteArray(16 * 1024)
                conn.inputStream.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            if (outFile.exists()) outFile.delete()
            tmpFile.renameTo(outFile)
            onProgress(1f)
            outFile
        }
    }

    fun buildInstallIntent(apkFile: File): InstallIntentResult {
        if (!apkFile.exists()) {
            return InstallIntentResult.Error("ダウンロード済みAPKが見つかりません")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return InstallIntentResult.RequestInstallPermission(permIntent)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return InstallIntentResult.LaunchInstaller(installIntent)
    }

    fun openReleasesInBrowserIntent(): Intent {
        return Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_PAGE_URL))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
