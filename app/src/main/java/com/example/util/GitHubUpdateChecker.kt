package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.RandomAccessFile
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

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
    private const val API_LIST_URL = "https://api.github.com/repos/$OWNER/$REPO/releases?per_page=5"
    private const val ATOM_FEED_URL = "https://github.com/$OWNER/$REPO/releases.atom"
    private const val EXPANDED_ASSETS_BASE = "https://github.com/$OWNER/$REPO/releases/expanded_assets/"

    private const val USER_AGENT = "Vigil-Android-App"
    private const val MIN_APK_BYTES = 1_048_576L
    private const val MAX_REDIRECTS = 5
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000

    private val versionCodeRegex = Regex("""versionCode\s*`?(\d+)`?""", RegexOption.IGNORE_CASE)
    private val buildRegex = Regex("""\(Build\s+(\d+)\)""", RegexOption.IGNORE_CASE)
    private val versionNameRegex = Regex("""v(\d+\.\d+(?:\.\d+)?)""")
    private val apkHrefRegex = Regex("""href="([^"]*/releases/download/[^"]+\.apk)"""", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("""<[^>]+>""")

    suspend fun fetchLatestRelease(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val failures = mutableListOf<String>()

        // 1) Primary: GitHub REST API /releases/latest
        when (val latestRes = fetchFromApiLatest()) {
            is UpdateCheckResult.Success -> return@withContext latestRes
            is UpdateCheckResult.Error -> failures.add("API latest: ${latestRes.message}")
        }

        // 2) Fallback 1: GitHub REST API /releases list (catches prereleases or missing "latest" flag)
        when (val listRes = fetchFromApiList()) {
            is UpdateCheckResult.Success -> return@withContext listRes
            is UpdateCheckResult.Error -> failures.add("API list: ${listRes.message}")
        }

        // 3) Fallback 2: github.com Atom feed (avoids api.github.com rate limits & regional blocks)
        when (val atomRes = fetchFromAtomFeed()) {
            is UpdateCheckResult.Success -> return@withContext atomRes
            is UpdateCheckResult.Error -> failures.add("Web feed: ${atomRes.message}")
        }

        val combined = failures.joinToString(" | ")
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

    private fun fetchFromApiLatest(): UpdateCheckResult {
        return try {
            val response = httpGetText(API_LATEST_URL, accept = "application/vnd.github+json")
            if (response.code != HttpURLConnection.HTTP_OK) {
                return UpdateCheckResult.Error("HTTP ${response.code}")
            }
            val json = JSONObject(response.body)
            val info = parseReleaseJson(json)
            if (info.apkDownloadUrl.isNullOrBlank()) {
                UpdateCheckResult.Error("no APK asset in latest release")
            } else {
                UpdateCheckResult.Success(info)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(describeException(e))
        }
    }

    private fun fetchFromApiList(): UpdateCheckResult {
        return try {
            val response = httpGetText(API_LIST_URL, accept = "application/vnd.github+json")
            if (response.code != HttpURLConnection.HTTP_OK) {
                return UpdateCheckResult.Error("HTTP ${response.code}")
            }
            val arr = JSONArray(response.body)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                val info = parseReleaseJson(obj)
                if (!info.apkDownloadUrl.isNullOrBlank()) {
                    return UpdateCheckResult.Success(info)
                }
            }
            UpdateCheckResult.Error("no published release with an APK")
        } catch (e: Exception) {
            UpdateCheckResult.Error(describeException(e))
        }
    }

    private fun fetchFromAtomFeed(): UpdateCheckResult {
        return try {
            val response = httpGetText(ATOM_FEED_URL, accept = "application/atom+xml, application/xml, text/xml")
            if (response.code != HttpURLConnection.HTTP_OK) {
                return UpdateCheckResult.Error("HTTP ${response.code}")
            }
            val parsed = parseFirstAtomEntry(response.body)
                ?: return UpdateCheckResult.Error("no releases in feed")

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

        return GitHubReleaseInfo(
            title = title,
            versionName = parsedVersionName,
            versionCode = parsedCode,
            tagName = tagName,
            releaseNotes = body,
            apkDownloadUrl = apkUrl,
        )
    }

    private fun parseFirstAtomEntry(xml: String): GitHubReleaseInfo? {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var insideEntry = false
        var currentTag = ""
        var title = ""
        var content = ""
        var linkHref = ""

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

                        return GitHubReleaseInfo(
                            title = cleanTitle,
                            versionName = parsedVersionName,
                            versionCode = parsedCode,
                            tagName = tagName,
                            releaseNotes = cleanNotes,
                            apkDownloadUrl = null,
                        )
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return null
    }

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        onProgress: (String) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "vigil_update.apk.part")
        val targetFile = File(context.cacheDir, "vigil_update.apk")

        try {
            withContext(Dispatchers.Main) { onProgress("Downloading update...") }
            val conn = openWithRedirects(
                apkUrl,
                accept = "application/vnd.android.package-archive, application/octet-stream, */*",
                connectTimeout = 15_000,
                readTimeout = 30_000,
            ) ?: run {
                withContext(Dispatchers.Main) { onProgress("Download failed: too many redirects.") }
                return@withContext false
            }

            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                    val code = conn.responseCode
                    withContext(Dispatchers.Main) { onProgress("Download failed (HTTP $code).") }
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
        } catch (e: Exception) {
            tempFile.delete()
            withContext(Dispatchers.Main) { onProgress("Update failed: ${describeException(e)}") }
            false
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

    private fun describeException(e: Exception): String = when (e) {
        is UnknownHostException -> "DNS error"
        is SocketTimeoutException -> "timed out"
        is SSLException -> "SSL error"
        else -> e.message?.take(60)?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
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
