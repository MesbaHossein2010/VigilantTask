package com.example.util

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.data.local.UpdateChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

enum class UpdateStage {
    IDLE,
    CONNECTING,
    DOWNLOADING,
    VERIFYING,
    SAVING,
    OPENED_INSTALLER,
    NEEDS_INSTALL_PERMISSION,
    MANUAL_INSTALL_REQUIRED,
    FAILED,
}

data class UpdateProgress(
    val stage: UpdateStage,
    val message: String,
    val detail: String? = null,
    val progress: Float? = null, // 0f..1f when total size is known; null = indeterminate
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val savedFileName: String? = null,
    val savedFile: File? = null,
    val canRetryInstallWithoutRedownload: Boolean = false,
    val isError: Boolean = false,
) {
    val isBusy: Boolean
        get() = stage == UpdateStage.CONNECTING ||
            stage == UpdateStage.DOWNLOADING ||
            stage == UpdateStage.VERIFYING ||
            stage == UpdateStage.SAVING
}

data class GitHubReleaseInfo(
    val title: String,
    val versionName: String,
    val versionCode: Int?,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
    val isPrerelease: Boolean = false,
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

    val uniqueKey: String
        get() = versionCode?.let { "code:$it" } ?: "tag:${tagName.lowercase()}"
}

sealed interface UpdateCheckResult {
    data class Success(val release: GitHubReleaseInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object GitHubUpdateChecker {
    private const val OWNER = "MesbaHossein2010"
    private const val REPO = "VigilantTask"

    const val RELEASES_PAGE_URL = "https://github.com/$OWNER/$REPO/releases/latest"
    private const val API_LATEST_URL = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
    private const val API_LIST_URL = "https://api.github.com/repos/$OWNER/$REPO/releases?per_page=20"
    private const val ATOM_FEED_URL = "https://github.com/$OWNER/$REPO/releases.atom"
    private const val EXPANDED_ASSETS_BASE = "https://github.com/$OWNER/$REPO/releases/expanded_assets/"

    private const val API_PREVIEW_TAG_URL = "https://api.github.com/repos/$OWNER/$REPO/releases/tags/preview-latest"
    private const val PREVIEW_TAG_PAGE_URL = "https://github.com/$OWNER/$REPO/releases/tag/preview-latest"
    private const val USER_AGENT = "Vigil-Android-App"
    private const val MIN_APK_BYTES = 1_048_576L
    private const val MAX_REDIRECTS = 5
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000

    private val versionCodeRegex = Regex("""versionCode\s*`?(\d+)`?""", RegexOption.IGNORE_CASE)
    private val buildRegex = Regex("""\(Build\s+(\d+)\)""", RegexOption.IGNORE_CASE)
    private val versionNameRegex = Regex("""v(\d+\.\d+(?:\.\d+)?(?:-[A-Za-z0-9.]+)?)""")
    private val prereleaseTagRegex = Regex("""(preview|beta|alpha|rc|dev|nightly)""", RegexOption.IGNORE_CASE)
    private val apkHrefRegex = Regex("""href="([^"]*/releases/download/[^"]+\.apk)"""", RegexOption.IGNORE_CASE)
    private val titleTagRegex = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("""<[^>]+>""")

    suspend fun fetchLatestRelease(
        channel: UpdateChannel = UpdateChannel.STABLE,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val failures = mutableListOf<String>()

        if (channel == UpdateChannel.PREVIEW) {
            // Collect preview-capable candidates so a stale/rate-limited list endpoint can never
            // silently drop back to the Stable-only /releases/latest build.
            val candidates = mutableListOf<Pair<String, GitHubReleaseInfo>>()

            when (val listRes = fetchFromApiList(includePrereleases = true)) {
                is UpdateCheckResult.Success -> candidates.add("api-list" to listRes.release)
                is UpdateCheckResult.Error -> failures.add("API list: ${listRes.message}")
            }

            // Directly check the rolling preview-latest tag when the list missed or returned only Stable
            val listHasPreview = candidates.any { it.second.isPrerelease }
            if (!listHasPreview) {
                when (val tagRes = fetchFromApiTag(API_PREVIEW_TAG_URL)) {
                    is UpdateCheckResult.Success -> candidates.add("api-tag" to tagRes.release)
                    is UpdateCheckResult.Error -> failures.add("API preview tag: ${tagRes.message}")
                }
            }

            // Fall back to zero-rate-limit web endpoints (Atom feed + direct preview tag page)
            // before ever considering Stable-only /releases/latest.
            if (candidates.none { it.second.isPrerelease }) {
                when (val atomRes = fetchFromAtomFeed(includePrereleases = true)) {
                    is UpdateCheckResult.Success -> candidates.add("atom" to atomRes.release)
                    is UpdateCheckResult.Error -> failures.add("Web feed: ${atomRes.message}")
                }
            }
            if (candidates.none { it.second.isPrerelease }) {
                when (val pageRes = fetchFromPreviewTagPage()) {
                    is UpdateCheckResult.Success -> candidates.add("tag-page" to pageRes.release)
                    is UpdateCheckResult.Error -> failures.add("Preview page: ${pageRes.message}")
                }
            }

            val best = candidates.maxWithOrNull(
                compareBy<Pair<String, GitHubReleaseInfo>> { it.second.versionCode ?: -1 }
                    .thenBy { if (it.second.isPrerelease) 1 else 0 }
            )
            if (best != null) {
                VigilDiagnostics.log(
                    "UpdateChecker",
                    "channel=PREVIEW src=${best.first} tag=${best.second.tagName} code=${best.second.versionCode} pre=${best.second.isPrerelease}" +
                        if (failures.isNotEmpty()) " (errors: ${failures.joinToString("; ")})" else "",
                )
                return@withContext UpdateCheckResult.Success(best.second)
            }

            // Last-resort fallback only when every preview-capable endpoint failed.
            when (val latestRes = fetchFromApiLatest()) {
                is UpdateCheckResult.Success -> {
                    VigilDiagnostics.warn(
                        "UpdateChecker",
                        "channel=PREVIEW fell back to api-latest tag=${latestRes.release.tagName} code=${latestRes.release.versionCode} (${failures.joinToString("; ")})",
                    )
                    return@withContext latestRes
                }
                is UpdateCheckResult.Error -> failures.add("API latest: ${latestRes.message}")
            }
        } else {
            // Stable channel strictly skips pre-releases so incomplete test builds never interrupt users.
            when (val latestRes = fetchFromApiLatest()) {
                is UpdateCheckResult.Success -> {
                    VigilDiagnostics.log(
                        "UpdateChecker",
                        "channel=STABLE src=api-latest tag=${latestRes.release.tagName} code=${latestRes.release.versionCode}",
                    )
                    return@withContext latestRes
                }
                is UpdateCheckResult.Error -> failures.add("API latest: ${latestRes.message}")
            }
            when (val listRes = fetchFromApiList(includePrereleases = false)) {
                is UpdateCheckResult.Success -> {
                    VigilDiagnostics.log(
                        "UpdateChecker",
                        "channel=STABLE src=api-list tag=${listRes.release.tagName} code=${listRes.release.versionCode}",
                    )
                    return@withContext listRes
                }
                is UpdateCheckResult.Error -> failures.add("API list: ${listRes.message}")
            }
            when (val atomRes = fetchFromAtomFeed(includePrereleases = false)) {
                is UpdateCheckResult.Success -> {
                    VigilDiagnostics.log(
                        "UpdateChecker",
                        "channel=STABLE src=atom tag=${atomRes.release.tagName} code=${atomRes.release.versionCode}",
                    )
                    return@withContext atomRes
                }
                is UpdateCheckResult.Error -> failures.add("Web feed: ${atomRes.message}")
            }
        }

        val combined = failures.joinToString(" | ")
        VigilDiagnostics.warn("UpdateChecker", "channel=${channel.name} failed: $combined")
        val friendly = when {
            combined.contains("HTTP 404") ->
                "Could not find a public release (HTTP 404). Make sure MesbaHossein2010/VigilantTask is public and has a published release."
            combined.contains("HTTP 403") || combined.contains("HTTP 429") ->
                "GitHub rate-limited this request (HTTP 403/429). Try again shortly or open Releases in your browser."
            combined.contains("DNS error") ->
                "Cannot reach GitHub (DNS error). Check your internet connection or VPN."
            combined.contains("timed out") ->
                "Connection to GitHub timed out. Check your internet connection or VPN."
            combined.contains("SSL error") ->
                "Secure connection to GitHub failed (SSL error). Check your device date/time or network proxy."
            else ->
                "Could not check for updates (${failures.lastOrNull() ?: "network error"})."
        }
        UpdateCheckResult.Error(friendly)
    }

    private fun fetchFromApiLatest(): UpdateCheckResult = fetchFromApiTag(API_LATEST_URL)

    private fun fetchFromApiTag(url: String): UpdateCheckResult {
        return try {
            val response = httpGetText(url, accept = "application/vnd.github+json")
            if (response.code != HttpURLConnection.HTTP_OK) {
                return UpdateCheckResult.Error("HTTP ${response.code}")
            }
            val json = JSONObject(response.body)
            val info = parseReleaseJson(json)
            if (info.apkDownloadUrl.isNullOrBlank()) {
                UpdateCheckResult.Error("no APK asset in release ${info.tagName}")
            } else {
                UpdateCheckResult.Success(info)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(describeException(e))
        }
    }

    private fun fetchFromApiList(includePrereleases: Boolean): UpdateCheckResult {
        return try {
            val response = httpGetText(API_LIST_URL, accept = "application/vnd.github+json")
            if (response.code != HttpURLConnection.HTTP_OK) {
                return UpdateCheckResult.Error("HTTP ${response.code}")
            }
            val arr = JSONArray(response.body)
            val candidates = mutableListOf<GitHubReleaseInfo>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                val info = parseReleaseJson(obj)
                if (!includePrereleases && info.isPrerelease) continue
                if (!info.apkDownloadUrl.isNullOrBlank()) {
                    candidates.add(info)
                }
            }
            val best = candidates.maxWithOrNull(
                compareBy<GitHubReleaseInfo> { it.versionCode ?: -1 }
                    .thenBy { if (it.isPrerelease && includePrereleases) 1 else 0 }
            )
            if (best != null) {
                UpdateCheckResult.Success(best)
            } else {
                UpdateCheckResult.Error(
                    if (includePrereleases) "no published release with an APK"
                    else "no stable release with an APK"
                )
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(describeException(e))
        }
    }

    private fun fetchFromPreviewTagPage(): UpdateCheckResult {
        return try {
            val response = httpGetText(PREVIEW_TAG_PAGE_URL, accept = "text/html,application/xhtml+xml")
            if (response.code != HttpURLConnection.HTTP_OK) {
                return UpdateCheckResult.Error("HTTP ${response.code}")
            }
            val htmlTitle = titleTagRegex.find(response.body)?.groupValues?.getOrNull(1)
                ?.substringBefore("· Release")
                ?.removePrefix("Release ")
                ?.replace("&middot;", "·")
                ?.trim()
                .orEmpty()
            val plain = response.body.replace(htmlTagRegex, " ").replace(Regex("""\s+"""), " ")
            val parsedCode = buildRegex.find(htmlTitle)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: versionCodeRegex.find(plain)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: buildRegex.find(plain)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val parsedVersionName = versionNameRegex.find(htmlTitle)?.groupValues?.getOrNull(1)
                ?: versionNameRegex.find(plain)?.groupValues?.getOrNull(1)
                ?: "preview-latest"
            val apkUrl = fetchApkUrlFromExpandedAssets("preview-latest")
                ?: return UpdateCheckResult.Error("no APK asset on preview-latest")

            UpdateCheckResult.Success(
                GitHubReleaseInfo(
                    title = htmlTitle.ifBlank { "Preview · Vigil v$parsedVersionName" },
                    versionName = parsedVersionName,
                    versionCode = parsedCode,
                    tagName = "preview-latest",
                    releaseNotes = "Latest Unstable preview build from GitHub.",
                    apkDownloadUrl = apkUrl,
                    isPrerelease = true,
                )
            )
        } catch (e: Exception) {
            UpdateCheckResult.Error(describeException(e))
        }
    }

    private fun fetchFromAtomFeed(includePrereleases: Boolean): UpdateCheckResult {
        return try {
            val response = httpGetText(ATOM_FEED_URL, accept = "application/atom+xml, application/xml, text/xml")
            if (response.code != HttpURLConnection.HTTP_OK) {
                return UpdateCheckResult.Error("HTTP ${response.code}")
            }
            val parsed = parseMatchingAtomEntry(response.body, includePrereleases)
                ?: return UpdateCheckResult.Error(
                    if (includePrereleases) "no releases in feed" else "no stable release in feed"
                )

            val apkUrl = fetchApkUrlFromExpandedAssets(parsed.tagName)
                ?: "https://github.com/$OWNER/$REPO/releases/download/${parsed.tagName}/vigil-latest.apk"

            UpdateCheckResult.Success(parsed.copy(apkDownloadUrl = apkUrl))
        } catch (e: Exception) {
            UpdateCheckResult.Error(describeException(e))
        }
    }

    private fun fetchApkUrlFromExpandedAssets(tagName: String): String? {
        return runCatching {
            val response = httpGetText(
                "$EXPANDED_ASSETS_BASE$tagName",
                accept = "text/html,application/xhtml+xml",
            )
            if (response.code != HttpURLConnection.HTTP_OK) return@runCatching null
            val href = apkHrefRegex.find(response.body)?.groupValues?.getOrNull(1) ?: return@runCatching null
            if (href.startsWith("http")) href else "https://github.com$href"
        }.getOrNull()
    }

    private fun parseReleaseJson(json: JSONObject): GitHubReleaseInfo {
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

        val isPre = json.optBoolean("prerelease", false) ||
            prereleaseTagRegex.containsMatchIn(tagName) ||
            prereleaseTagRegex.containsMatchIn(title)

        return GitHubReleaseInfo(
            title = title,
            versionName = parsedVersionName,
            versionCode = parsedCode,
            tagName = tagName,
            releaseNotes = body,
            apkDownloadUrl = apkUrl,
            isPrerelease = isPre,
        )
    }

    private fun parseMatchingAtomEntry(xml: String, includePrereleases: Boolean): GitHubReleaseInfo? {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var insideEntry = false
        var currentTag = ""
        var title = ""
        var content = ""
        var linkHref = ""
        val candidates = mutableListOf<GitHubReleaseInfo>()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.lowercase()
                    currentTag = name
                    if (name == "entry") {
                        insideEntry = true
                    } else if (insideEntry && name == "link") {
                        val href = parser.getAttributeValue(null, "href")
                        if (!href.isNullOrBlank()) linkHref = href
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideEntry) {
                        when (currentTag) {
                            "title" -> title += parser.text
                            "content" -> content += parser.text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("entry", ignoreCase = true) && insideEntry) {
                        val tagName = linkHref.substringAfterLast("/releases/tag/", missingDelimiterValue = "")
                            .substringBefore("?")
                            .trim()
                            .ifBlank { "latest" }
                        val cleanTitle = title.trim()
                        val cleanNotes = content.replace(htmlTagRegex, " ")
                            .replace("&nbsp;", " ")
                            .replace("&amp;", "&")
                            .replace("&lt;", "<")
                            .replace("&gt;", ">")
                            .replace("&quot;", "\"")
                            .replace("&#39;", "'")
                            .replace(Regex("""\s+"""), " ")
                            .trim()
                        val parsedCode = versionCodeRegex.find(cleanNotes)?.groupValues?.getOrNull(1)?.toIntOrNull()
                            ?: buildRegex.find(cleanTitle)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        val parsedVersionName = versionNameRegex.find(cleanTitle)?.groupValues?.getOrNull(1)
                            ?: tagName.removePrefix("v")

                        val isPre = prereleaseTagRegex.containsMatchIn(tagName) ||
                            prereleaseTagRegex.containsMatchIn(cleanTitle)
                        if (includePrereleases || !isPre) {
                            candidates.add(
                                GitHubReleaseInfo(
                                    title = cleanTitle,
                                    versionName = parsedVersionName,
                                    versionCode = parsedCode,
                                    tagName = tagName,
                                    releaseNotes = cleanNotes,
                                    apkDownloadUrl = null,
                                    isPrerelease = isPre,
                                )
                            )
                        }
                        insideEntry = false
                        title = ""
                        content = ""
                        linkHref = ""
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return candidates.maxWithOrNull(
            compareBy<GitHubReleaseInfo> { it.versionCode ?: -1 }
                .thenBy { if (it.isPrerelease && includePrereleases) 1 else 0 }
        )
    }

    suspend fun downloadAndInstall(
        context: Context,
        release: GitHubReleaseInfo,
        forceRedownload: Boolean = false,
        onProgress: (UpdateProgress) -> Unit,
    ): UpdateProgress = withContext(Dispatchers.IO) {
        val apkUrl = release.apkDownloadUrl
        if (apkUrl.isNullOrBlank()) {
            val fail = UpdateProgress(
                stage = UpdateStage.FAILED,
                message = "No direct APK file was found on this release.",
                detail = "Open GitHub Releases in your browser to download it manually.",
                isError = true,
            )
            withContext(Dispatchers.Main) { onProgress(fail) }
            return@withContext fail
        }

        val safeVersion = release.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
        val displayName = "Vigil-v$safeVersion.apk"
        val tempFile = File(context.cacheDir, "vigil_update.apk.part")
        val targetFile = File(context.cacheDir, displayName)

        suspend fun emit(p: UpdateProgress) {
            withContext(Dispatchers.Main) { onProgress(p) }
        }

        try {
            // Reuse already verified cached APK when user taps retry/re-open instead of re-downloading
            val needsDownload = forceRedownload || !targetFile.exists() || targetFile.length() < MIN_APK_BYTES || !hasZipMagicBytes(targetFile)

            if (needsDownload) {
                emit(
                    UpdateProgress(
                        stage = UpdateStage.CONNECTING,
                        message = "Connecting to GitHub...",
                        detail = "Preparing $displayName",
                        progress = null,
                    )
                )

                val conn = openWithRedirects(
                    apkUrl,
                    accept = "application/vnd.android.package-archive, application/octet-stream, */*",
                    connectTimeout = 15_000,
                    readTimeout = 30_000,
                ) ?: run {
                    val fail = UpdateProgress(
                        stage = UpdateStage.FAILED,
                        message = "Too many redirects from GitHub.",
                        detail = "Try opening the Releases page in your browser instead.",
                        isError = true,
                    )
                    emit(fail)
                    return@withContext fail
                }

                try {
                    val code = conn.responseCode
                    if (code != HttpURLConnection.HTTP_OK) {
                        val fail = UpdateProgress(
                            stage = UpdateStage.FAILED,
                            message = "Download failed (HTTP $code).",
                            detail = when (code) {
                                404 -> "The release APK asset could not be found. It may have been removed or renamed on GitHub."
                                403, 429 -> "GitHub temporarily rate-limited or blocked this download. Try again shortly or open it in your browser."
                                in 500..599 -> "GitHub's servers returned an error (HTTP $code). Please try again shortly."
                                else -> "GitHub returned an unexpected response (HTTP $code)."
                            },
                            isError = true,
                        )
                        emit(fail)
                        return@withContext fail
                    }

                    val expectedLength = conn.contentLengthLong
                    if (tempFile.exists()) tempFile.delete()

                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var lastReportTime = 0L

                    emit(
                        UpdateProgress(
                            stage = UpdateStage.DOWNLOADING,
                            message = "Downloading update...",
                            detail = if (expectedLength > 0L) "0 MB / ${formatBytes(expectedLength)}" else "Starting download...",
                            progress = if (expectedLength > 0L) 0f else null,
                            bytesDownloaded = 0L,
                            totalBytes = expectedLength,
                        )
                    )

                    conn.inputStream.use { input ->
                        tempFile.outputStream().use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastReportTime >= 80L || (expectedLength > 0L && downloaded >= expectedLength)) {
                                    lastReportTime = now
                                    val frac = if (expectedLength > 0L) {
                                        (downloaded.toFloat() / expectedLength.toFloat()).coerceIn(0f, 1f)
                                    } else null
                                    val pctText = frac?.let { " · ${(it * 100).toInt()}%" }.orEmpty()
                                    emit(
                                        UpdateProgress(
                                            stage = UpdateStage.DOWNLOADING,
                                            message = "Downloading $displayName",
                                            detail = if (expectedLength > 0L) {
                                                "${formatBytes(downloaded)} / ${formatBytes(expectedLength)}$pctText"
                                            } else {
                                                "${formatBytes(downloaded)} downloaded"
                                            },
                                            progress = frac,
                                            bytesDownloaded = downloaded,
                                            totalBytes = expectedLength,
                                        )
                                    )
                                }
                            }
                        }
                    }

                    emit(
                        UpdateProgress(
                            stage = UpdateStage.VERIFYING,
                            message = "Verifying APK integrity...",
                            detail = formatBytes(downloaded),
                            progress = 1f,
                            bytesDownloaded = downloaded,
                            totalBytes = expectedLength,
                        )
                    )

                    if (tempFile.length() < MIN_APK_BYTES || (expectedLength > 0L && tempFile.length() != expectedLength)) {
                        val got = tempFile.length()
                        tempFile.delete()
                        val fail = UpdateProgress(
                            stage = UpdateStage.FAILED,
                            message = "Download incomplete.",
                            detail = if (expectedLength > 0L) {
                                "Only ${formatBytes(got)} of ${formatBytes(expectedLength)} arrived before the connection ended."
                            } else {
                                "Only ${formatBytes(got)} received — the file is smaller than a valid Vigil APK."
                            },
                            isError = true,
                        )
                        emit(fail)
                        return@withContext fail
                    }

                    if (!hasZipMagicBytes(tempFile)) {
                        tempFile.delete()
                        val fail = UpdateProgress(
                            stage = UpdateStage.FAILED,
                            message = "Downloaded file is not a valid APK.",
                            detail = "GitHub or your network returned a non-APK response (such as an error page). Try opening the Releases page in your browser.",
                            isError = true,
                        )
                        emit(fail)
                        return@withContext fail
                    }

                    // Remove older cached APK files so cache stays lean
                    context.cacheDir.listFiles()?.forEach { f ->
                        if (f.name.startsWith("Vigil-v") && f.name.endsWith(".apk") && f.name != displayName) {
                            f.delete()
                        }
                    }
                    if (targetFile.exists()) targetFile.delete()
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                } finally {
                    conn.disconnect()
                }
            }

            // Decide cleanly how to hand off to Android installer — NEVER silently fail & loop
            val hasManifestPerm = hasRequestInstallPermission(context)
            val canInstallDirectly = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                (hasManifestPerm && context.packageManager.canRequestPackageInstalls())

            if (!canInstallDirectly) {
                if (hasManifestPerm) {
                    val needsPerm = UpdateProgress(
                        stage = UpdateStage.NEEDS_INSTALL_PERMISSION,
                        message = "Permission needed to install updates",
                        detail = "Enable \"Install unknown apps\" for Vigil, then tap \"Re-open Installer\" — no re-download needed.",
                        progress = 1f,
                        savedFileName = displayName,
                        savedFile = targetFile,
                        canRetryInstallWithoutRedownload = true,
                    )
                    emit(needsPerm)
                    return@withContext needsPerm
                } else {
                    emit(
                        UpdateProgress(
                            stage = UpdateStage.SAVING,
                            message = "Saving to Downloads...",
                            detail = displayName,
                            progress = 1f,
                        )
                    )
                    val savedOk = saveApkToDownloads(context, targetFile, displayName)
                    val manual = UpdateProgress(
                        stage = UpdateStage.MANUAL_INSTALL_REQUIRED,
                        message = if (savedOk) "Saved to Downloads/$displayName" else "APK downloaded and verified",
                        detail = if (savedOk) {
                            "Android blocks silent in-app install in this build (Google Play policy). Tap \"Open Downloads\" and tap $displayName to update in place."
                        } else {
                            "Android blocks in-app install in this build (Google Play policy). Tap \"Open in Browser\" to install from GitHub."
                        },
                        progress = 1f,
                        savedFileName = displayName,
                        savedFile = targetFile,
                        canRetryInstallWithoutRedownload = true,
                    )
                    emit(manual)
                    return@withContext manual
                }
            }

            val launched = launchPackageInstaller(context, targetFile)
            val result = if (launched.first) {
                UpdateProgress(
                    stage = UpdateStage.OPENED_INSTALLER,
                    message = "Installer opened",
                    detail = "Confirm the update on Android's screen. If you closed it, tap \"Re-open Installer\" below.",
                    progress = 1f,
                    savedFileName = displayName,
                    savedFile = targetFile,
                    canRetryInstallWithoutRedownload = true,
                )
            } else {
                UpdateProgress(
                    stage = UpdateStage.FAILED,
                    message = "Could not open Android installer.",
                    detail = launched.second,
                    savedFileName = displayName,
                    savedFile = targetFile,
                    canRetryInstallWithoutRedownload = true,
                    isError = true,
                )
            }
            emit(result)
            result
        } catch (e: Exception) {
            tempFile.delete()
            val fail = UpdateProgress(
                stage = UpdateStage.FAILED,
                message = "Update failed: ${describeException(e)}",
                detail = detailedExceptionHint(e),
                isError = true,
            )
            emit(fail)
            fail
        }
    }

    fun hasRequestInstallPermission(context: Context): Boolean {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            }
            info.requestedPermissions?.contains("android.permission.REQUEST_INSTALL_PACKAGES") == true
        }.getOrDefault(false)
    }

    fun launchPackageInstaller(context: Context, apkFile: File): Pair<Boolean, String?> {
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true to null
        } catch (e: ActivityNotFoundException) {
            false to "No APK installer app was found on this device. Open the file from your Downloads folder."
        } catch (e: Exception) {
            false to (e.message?.takeIf { it.isNotBlank() } ?: "Android blocked launching the installer.")
        }
    }

    fun openDownloadsApp(context: Context): Boolean {
        return runCatching {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openUnknownSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }

    private fun saveApkToDownloads(context: Context, sourceFile: File, displayName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: return false
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                    true
                } catch (e: Exception) {
                    resolver.delete(itemUri, null, null)
                    false
                }
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            val kb = bytes / 1024.0
            String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }

    private data class HttpTextResponse(val code: Int, val body: String)

    private fun httpGetText(url: String, accept: String): HttpTextResponse {
        val conn = openWithRedirects(
            url,
            accept = accept,
            connectTimeout = CONNECT_TIMEOUT_MS,
            readTimeout = READ_TIMEOUT_MS,
        ) ?: return HttpTextResponse(code = 0, body = "")
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            HttpTextResponse(code, body)
        } finally {
            conn.disconnect()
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
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Pragma", "no-cache")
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

    private fun describeException(e: Exception): String = when {
        e is UnknownHostException -> "DNS error"
        e is SocketTimeoutException -> "timed out"
        e is SSLException -> "SSL error"
        e is IOException && (e.message?.contains("ENOSPC", true) == true || e.message?.contains("No space", true) == true) ->
            "storage full"
        else -> e.message?.take(60)?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
    }

    private fun detailedExceptionHint(e: Exception): String = when {
        e is UnknownHostException -> "Could not reach GitHub. Check your internet connection or VPN."
        e is SocketTimeoutException -> "The download timed out. Your connection may be slow or blocking GitHub."
        e is SSLException -> "A secure HTTPS connection could not be established. Check your device date/time or proxy."
        e is IOException && (e.message?.contains("ENOSPC", true) == true || e.message?.contains("No space", true) == true) ->
            "Free up some storage space on your device and try downloading again."
        else -> "You can also open GitHub Releases in your browser to download the APK directly."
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
