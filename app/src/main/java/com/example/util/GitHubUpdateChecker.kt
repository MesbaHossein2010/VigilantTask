package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val title: String,
    val versionName: String,
    val versionCode: Int?,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
) {
    fun isNewerThan(currentVersionCode: Int, currentVersionName: String): Boolean {
        if (versionCode != null) {
            return versionCode > currentVersionCode
        }
        if (tagName.equals("latest", ignoreCase = true)) {
            return false
        }
        return tagName.removePrefix("v") != currentVersionName.removePrefix("v")
    }

    val displayLabel: String
        get() = when {
            title.isNotBlank() -> title
            versionCode != null -> "v$versionName (Build $versionCode)"
            else -> tagName
        }
}

object GitHubUpdateChecker {
    private const val API_URL = "https://api.github.com/repos/MesbaHossein2010/VigilantTask/releases/latest"
    private const val USER_AGENT = "Vigil-Android-App"
    private const val MIN_APK_BYTES = 1_048_576L
    private const val MAX_REDIRECTS = 5

    private val versionCodeRegex = Regex("""versionCode\s*`?(\d+)`?""", RegexOption.IGNORE_CASE)
    private val buildRegex = Regex("""\(Build\s+(\d+)\)""", RegexOption.IGNORE_CASE)
    private val versionNameRegex = Regex("""v(\d+\.\d+(?:\.\d+)?)""")

    suspend fun fetchLatestRelease(): GitHubReleaseInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = openWithRedirects(API_URL, accept = "application/vnd.github+json", connectTimeout = 8000, readTimeout = 8000)
                ?: return@runCatching null
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(jsonStr)
                val tagName = json.optString("tag_name", "")
                val title = json.optString("name", "")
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
                val parsedCode = versionCodeRegex.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: buildRegex.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()
                val parsedVersionName = versionNameRegex.find(title)?.groupValues?.getOrNull(1)
                    ?: tagName.removePrefix("v")

                GitHubReleaseInfo(
                    title = title,
                    versionName = parsedVersionName,
                    versionCode = parsedCode,
                    tagName = tagName,
                    releaseNotes = body,
                    apkDownloadUrl = apkUrl,
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        onProgress: (String) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "vigil_update.apk.part")
        val targetFile = File(context.cacheDir, "vigil_update.apk")

        runCatching {
            withContext(Dispatchers.Main) { onProgress("Downloading update...") }
            val conn = openWithRedirects(
                apkUrl,
                accept = "application/vnd.android.package-archive, application/octet-stream, */*",
                connectTimeout = 15000,
                readTimeout = 30000,
            ) ?: run {
                withContext(Dispatchers.Main) { onProgress("Download failed: could not reach GitHub.") }
                return@withContext false
            }

            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                    withContext(Dispatchers.Main) { onProgress("Download failed (HTTP ${conn.responseCode}).") }
                    return@withContext false
                }

                val expectedLength = conn.contentLengthLong
                if (tempFile.exists()) tempFile.delete()

                conn.inputStream.use { input ->
                    tempFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }

                if (tempFile.length() < MIN_APK_BYTES || (expectedLength > 0L && tempFile.length() != expectedLength)) {
                    tempFile.delete()
                    withContext(Dispatchers.Main) { onProgress("Download incomplete. Please try again.") }
                    return@withContext false
                }

                if (!hasZipMagicBytes(tempFile)) {
                    tempFile.delete()
                    withContext(Dispatchers.Main) { onProgress("Downloaded file is not a valid APK.") }
                    return@withContext false
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
            } finally {
                conn.disconnect()
            }

            withContext(Dispatchers.Main) {
                onProgress("Opening installer...")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
            true
        }.getOrElse {
            tempFile.delete()
            withContext(Dispatchers.Main) { onProgress("Failed to download or launch installer.") }
            false
        }
    }

    private fun openWithRedirects(
        initialUrl: String,
        accept: String,
        connectTimeout: Int,
        readTimeout: Int,
    ): HttpURLConnection? {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", USER_AGENT)
                this.connectTimeout = connectTimeout
                this.readTimeout = readTimeout
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        return null
    }

    private fun hasZipMagicBytes(file: File): Boolean = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < 4L) return@use false
            val b0 = raf.readUnsignedByte()
            val b1 = raf.readUnsignedByte()
            val b2 = raf.readUnsignedByte()
            val b3 = raf.readUnsignedByte()
            b0 == 0x50 && b1 == 0x4B && b2 == 0x03 && b3 == 0x04
        }
    }.getOrDefault(false)
}
