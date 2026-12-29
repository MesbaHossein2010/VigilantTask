package com.example.ai

import com.example.util.VigilDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class WebSearchResult(
    val summary: String,
    val sources: List<WebSource>,
    val providerLabel: String,
)

/**
 * Multi-tier live web search helper so Vigil AI can look up real-world event dates/times
 * even on free-tier Gemini keys (where Google Search grounding returns HTTP 429 without billing)
 * and on OpenAI-compatible providers.
 *
 * Order:
 * 1. Optional Tavily API key (1,000 free searches/mo, no credit card, official JSON API).
 * 2. Gemini Google Search grounding (when using Gemini — works automatically if billing is enabled).
 * 3. Free built-in DuckDuckGo HTML / Lite fallback (zero API key required).
 */
object VigilWebSearch {
    private const val TAG = "VigilWebSearch"
    private const val TAVILY_ENDPOINT = "https://api.tavily.com/search"
    private const val DDG_HTML_BASE = "https://html.duckduckgo.com/html/?q="
    private const val DDG_LITE_ENDPOINT = "https://lite.duckduckgo.com/lite/"
    private const val TIMEOUT_MS = 18_000
    private const val MAX_RESULTS = 5
    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val DDG_HTML_ANCHOR_REGEX = Regex(
        pattern = """<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val DDG_HTML_SNIPPET_REGEX = Regex(
        pattern = """<(?:a|div)[^>]*class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</(?:a|div)>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val DDG_LITE_ANCHOR_REGEX = Regex(
        pattern = """<a[^>]*class=['"][^'"]*result-link[^'"]*['"][^>]*href=['"]([^'"]+)['"][^>]*>(.*?)</a>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val DDG_LITE_SNIPPET_REGEX = Regex(
        pattern = """<td[^>]*class=['"][^'"]*result-snippet[^'"]*['"][^>]*>(.*?)</td>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val NUMERIC_ENTITY_REGEX = Regex("&#(\\d+);")
    private val HEX_ENTITY_REGEX = Regex("&#[xX]([0-9a-fA-F]+);")

    suspend fun search(
        query: String,
        priorityOrder: List<com.example.data.local.WebSearchBackend> = com.example.data.local.WebSearchBackend.defaultOrder,
        disabledBackends: Set<com.example.data.local.WebSearchBackend> = emptySet(),
        tavilyApiKey: String?,
        geminiGroundingCall: (suspend () -> WebSearchResult)?,
        onProgressText: (String) -> Unit,
    ): WebSearchResult = withContext(Dispatchers.IO) {
        val errors = mutableListOf<String>()
        val ordered = com.example.data.local.WebSearchBackend.normalizeOrder(priorityOrder.map { it.name })
            .filter { it !in disabledBackends }

        if (ordered.isEmpty()) {
            throw IllegalStateException("All web search sources are turned off in Settings → Vigil AI & API Key.")
        }

        var triedAny = false
        for (backend in ordered) {
            when (backend) {
                com.example.data.local.WebSearchBackend.TAVILY -> {
                    if (tavilyApiKey.isNullOrBlank()) continue
                    if (triedAny) onProgressText("Trying Tavily…")
                    triedAny = true
                    try {
                        return@withContext searchWithTavily(query, tavilyApiKey)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val safeMsg = (e.message ?: e.javaClass.simpleName).replace(tavilyApiKey, "[key]").take(180)
                        errors.add("Tavily: $safeMsg")
                        VigilDiagnostics.warn(TAG, "Tavily search failed: $safeMsg")
                    }
                }
                com.example.data.local.WebSearchBackend.GEMINI_GROUNDING -> {
                    if (geminiGroundingCall == null) continue
                    if (triedAny) onProgressText("Trying Gemini Search…")
                    triedAny = true
                    try {
                        return@withContext geminiGroundingCall()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val msg = (e.message ?: e.javaClass.simpleName).replace("\n", " | ").trim()
                        val summary = if ("429" in msg) {
                            "Gemini grounding: HTTP 429 (free-tier keys do not include Google Search grounding)"
                        } else {
                            "Gemini grounding: ${msg.take(200)}"
                        }
                        errors.add(summary)
                        VigilDiagnostics.warn(TAG, "Gemini grounding failed, trying next source: ${summary.take(180)}")
                    }
                }
                com.example.data.local.WebSearchBackend.DUCKDUCKGO -> {
                    onProgressText(if (triedAny) "Falling back to DuckDuckGo…" else "Searching DuckDuckGo…")
                    triedAny = true
                    try {
                        return@withContext searchWithDuckDuckGoHtml(query)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val msg = (e.message ?: e.javaClass.simpleName).take(140)
                        errors.add("DuckDuckGo HTML: $msg")
                        VigilDiagnostics.warn(TAG, "DDG HTML failed: $msg")
                    }

                    try {
                        return@withContext searchWithDuckDuckGoLite(query)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val msg = (e.message ?: e.javaClass.simpleName).take(140)
                        errors.add("DuckDuckGo Lite: $msg")
                        VigilDiagnostics.warn(TAG, "DDG Lite failed: $msg")
                    }
                }
            }
        }

        if (!triedAny) {
            throw IllegalStateException(
                "No enabled web search source is ready right now (check your Tavily key, Gemini provider, or enable DuckDuckGo in Settings → Vigil AI & API Key)."
            )
        }

        val finalError = buildString {
            append(errors.joinToString("\n"))
            if (tavilyApiKey.isNullOrBlank() && com.example.data.local.WebSearchBackend.TAVILY !in disabledBackends) {
                append("\nTip: Add a free Tavily API key (1,000 searches/mo, no credit card) in Settings → Vigil AI & API Key for reliable search.")
            }
        }
        throw IllegalStateException(finalError)
    }

    private fun searchWithTavily(query: String, apiKey: String): WebSearchResult {
        val payload = JSONObject().apply {
            put("api_key", apiKey)
            put("query", query)
            put("search_depth", "basic")
            put("max_results", MAX_RESULTS)
            put("include_answer", true)
        }
        val conn = (URL(TAVILY_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use {
                it.write(payload.toString())
                it.flush()
            }
            val code = conn.responseCode
            val stream = (if (code in 200..299) conn.inputStream else conn.errorStream)
            val body = stream?.let { BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
            if (code !in 200..299) {
                val errDetail = runCatching { JSONObject(body).optString("detail") }.getOrDefault("").ifBlank { "HTTP $code" }
                throw IllegalStateException(errDetail)
            }
            val root = JSONObject(body)
            val answer = root.optString("answer").trim()
            val resultsArr = root.optJSONArray("results")
            val sources = mutableListOf<WebSource>()
            val snippets = mutableListOf<String>()
            if (resultsArr != null) {
                for (i in 0 until resultsArr.length()) {
                    val item = resultsArr.optJSONObject(i) ?: continue
                    val uri = item.optString("url").trim()
                    if (!isHttpUrl(uri)) continue
                    val title = item.optString("title").trim().ifBlank { hostLabel(uri) }.take(60)
                    val content = item.optString("content").trim().replace(WHITESPACE_REGEX, " ").take(320)
                    if (sources.none { it.uri == uri } && sources.size < MAX_RESULTS) {
                        sources.add(WebSource(title = title.take(48), uri = uri))
                    }
                    if (content.isNotBlank()) {
                        snippets.add("• $title ($uri): $content")
                    }
                }
            }
            val summary = buildString {
                if (answer.isNotBlank()) {
                    appendLine("Direct answer: $answer")
                }
                if (snippets.isNotEmpty()) {
                    append(snippets.joinToString("\n"))
                }
            }.trim()
            if (summary.isBlank()) throw IllegalStateException("No search results returned")
            return WebSearchResult(
                summary = summary.take(2400),
                sources = sources,
                providerLabel = "Tavily",
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun searchWithDuckDuckGoHtml(query: String): WebSearchResult {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val conn = (URL("$DDG_HTML_BASE$encoded").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", BROWSER_UA)
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        try {
            val code = conn.responseCode
            val stream = (if (code in 200..299) conn.inputStream else conn.errorStream)
            val html = stream?.let { BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            if (isDuckDuckGoChallenge(html)) {
                throw IllegalStateException("Rate-limited / verification challenge")
            }
            return parseDuckDuckGoResults(
                html = html,
                anchorRegex = DDG_HTML_ANCHOR_REGEX,
                snippetRegex = DDG_HTML_SNIPPET_REGEX,
                providerLabel = "DuckDuckGo",
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun searchWithDuckDuckGoLite(query: String): WebSearchResult {
        val formBody = "q=${URLEncoder.encode(query, "UTF-8")}"
        val conn = (URL(DDG_LITE_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", BROWSER_UA)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        try {
            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use {
                it.write(formBody)
                it.flush()
            }
            val code = conn.responseCode
            val stream = (if (code in 200..299) conn.inputStream else conn.errorStream)
            val html = stream?.let { BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).use(BufferedReader::readText) }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            if (isDuckDuckGoChallenge(html)) {
                throw IllegalStateException("Rate-limited / verification challenge")
            }
            return parseDuckDuckGoResults(
                html = html,
                anchorRegex = DDG_LITE_ANCHOR_REGEX,
                snippetRegex = DDG_LITE_SNIPPET_REGEX,
                providerLabel = "DuckDuckGo",
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun isDuckDuckGoChallenge(html: String): Boolean {
        val lower = html.lowercase(Locale.US)
        return "anomaly-modal" in lower || "select all squares containing" in lower || "bots use duckduckgo" in lower
    }

    private fun parseDuckDuckGoResults(
        html: String,
        anchorRegex: Regex,
        snippetRegex: Regex,
        providerLabel: String,
    ): WebSearchResult {
        val anchors = anchorRegex.findAll(html).toList()
        val snippets = snippetRegex.findAll(html).map { cleanHtml(it.groupValues[1]) }.toList()

        val sources = mutableListOf<WebSource>()
        val lines = mutableListOf<String>()
        for ((idx, match) in anchors.withIndex()) {
            val rawHref = match.groupValues[1]
            val url = unwrapDuckDuckGoUrl(decodeEntities(rawHref)) ?: continue
            if (!isHttpUrl(url)) continue
            if (sources.any { it.uri == url }) continue

            val title = cleanHtml(match.groupValues[2]).ifBlank { hostLabel(url) }.take(70)
            val snippet = snippets.getOrNull(idx).orEmpty().take(320)
            sources.add(WebSource(title = title.take(48), uri = url))
            lines.add(
                if (snippet.isNotBlank()) "• $title ($url): $snippet"
                else "• $title ($url)"
            )
            if (sources.size >= MAX_RESULTS) break
        }

        if (sources.isEmpty()) {
            throw IllegalStateException("No search results parsed")
        }
        return WebSearchResult(
            summary = lines.joinToString("\n").take(2400),
            sources = sources,
            providerLabel = providerLabel,
        )
    }

    private fun unwrapDuckDuckGoUrl(rawHref: String): String? {
        val trimmed = rawHref.trim()
        if (trimmed.isBlank()) return null
        val full = if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
        if ("duckduckgo.com/l/" in full && "uddg=" in full) {
            val encodedTarget = full.substringAfter("uddg=").substringBefore("&")
            return runCatching { URLDecoder.decode(encodedTarget, "UTF-8") }.getOrNull()
        }
        return full
    }

    private fun cleanHtml(raw: String): String {
        val noTags = HTML_TAG_REGEX.replace(raw, " ")
        return decodeEntities(noTags).replace(WHITESPACE_REGEX, " ").trim()
    }

    private fun decodeEntities(input: String): String {
        var out = input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        out = NUMERIC_ENTITY_REGEX.replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.let { code -> runCatching { code.toChar().toString() }.getOrNull() } ?: m.value
        }
        out = HEX_ENTITY_REGEX.replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.let { code -> runCatching { code.toChar().toString() }.getOrNull() } ?: m.value
        }
        return out
    }

    private fun isHttpUrl(uri: String): Boolean =
        uri.startsWith("https://", ignoreCase = true) || uri.startsWith("http://", ignoreCase = true)

    private fun hostLabel(uri: String): String =
        runCatching { URL(uri).host.removePrefix("www.") }.getOrDefault("Source")
}
