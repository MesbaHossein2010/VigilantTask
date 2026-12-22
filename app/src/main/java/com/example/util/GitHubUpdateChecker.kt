package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
)

object GitHubUpdateChecker {
    private const val API_URL = "https://api.github.com/repos/MesbaHossein2010/VigilantTask/releases/latest"

    suspend fun fetchLatestRelease(): GitHubReleaseInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(API_URL)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Vigil-Android-App")
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode != 200) return@runCatching null
            val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(jsonStr)
            val tagName = json.optString("tag_name", "")
            val body = json.optString("body", "No release notes provided.")
            val assets = json.optJSONArray("assets")
            var apkUrl: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i)
                    val name = asset?.optString("name", "") ?: ""
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset?.optString("browser_download_url")
                        break
                    }
                }
            }
            GitHubReleaseInfo(
                versionName = tagName.removePrefix("v"),
                tagName = tagName,
                releaseNotes = body,
                apkDownloadUrl = apkUrl,
            )
        }.getOrNull()
    }

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        onProgress: (String) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            onProgress("Downloading update...")
            val url = URL(apkUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
            }
            if (conn.responseCode != 200) return@withContext false

            val file = File(context.cacheDir, "vigil_update.apk")
            if (file.exists()) file.delete()

            conn.inputStream.use { input ->
                file.outputStream().use { output ->
                    input.copyTo(output)
                }
            }

            onProgress("Installing update...")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
