package com.example.ai

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.util.VigilDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Thrown when DuckDuckGo actively serves a human verification / CAPTCHA page
 * even inside a real Android Chromium WebView (typically caused by a flagged VPN or shared IP).
 */
class DuckDuckGoChallengeException(message: String) : IllegalStateException(message)

/**
 * Runs DuckDuckGo searches inside a headless Android Chromium [WebView] so requests use a
 * genuine mobile Chrome TLS/HTTP2 fingerprint, real Client Hints, real JS execution, and a
 * persistent [CookieManager] session instead of easily flagged raw Java `HttpURLConnection` sockets.
 */
object DuckDuckGoWebViewSearch {
    private const val TAG = "DdgWebViewSearch"
    private const val MAX_RESULTS = 5
    private const val WEB_TIMEOUT_MS = 14_000L
    private const val HTML_TIMEOUT_MS = 10_000L
    private const val POLL_INTERVAL_MS = 400L

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val VERSION_TOKEN_REGEX = Regex("""Version/\d+\.\d+\s*""")

    /**
     * Strips `; wv)` and `Version/X.X` from the device's real WebView User-Agent so the
     * User-Agent matches the exact installed Chromium TLS fingerprint and JS APIs without
     * broadcasting an embedded WebView signature.
     */
    fun buildCleanMobileUserAgent(context: Context): String? {
        val raw = runCatching { WebSettings.getDefaultUserAgent(context.applicationContext) }.getOrNull()
            ?: return null
        return raw
            .replace("; wv)", ")")
            .replace(VERSION_TOKEN_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .takeIf { it.isNotBlank() }
    }

    fun isVerificationErrorMessage(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return "duckduckgo" in lower && (
            "captcha" in lower ||
                "verification" in lower ||
                "verify duckduckgo" in lower ||
                "challenge" in lower ||
                "anomaly" in lower
            )
    }

    suspend fun search(
        context: Context,
        query: String,
    ): WebSearchResult {
        val appContext = context.applicationContext
        val encoded = URLEncoder.encode(query, "UTF-8")

        // 1) Primary: standard consumer DuckDuckGo SERP (less aggressively gated than /html/ or /lite/).
        val mainUrl = "https://duckduckgo.com/?q=$encoded&ia=web"
        val mainAttempt = runCatching {
            runWebViewScrape(
                appContext = appContext,
                url = mainUrl,
                timeoutMs = WEB_TIMEOUT_MS,
                modeLabel = "web",
            )
        }
        if (mainAttempt.isSuccess) {
            return mainAttempt.getOrThrow()
        }
        val mainErr = mainAttempt.exceptionOrNull()
        if (mainErr is DuckDuckGoChallengeException) {
            throw mainErr
        }
        VigilDiagnostics.warn(TAG, "DDG WebView main SERP failed: ${mainErr?.message?.take(140)}")

        // 2) Secondary inside the same real Chromium engine: lightweight server-rendered /html/.
        val htmlUrl = "https://html.duckduckgo.com/html/?q=$encoded&kl=wt-wt"
        val htmlAttempt = runCatching {
            runWebViewScrape(
                appContext = appContext,
                url = htmlUrl,
                timeoutMs = HTML_TIMEOUT_MS,
                modeLabel = "html",
            )
        }
        if (htmlAttempt.isSuccess) {
            return htmlAttempt.getOrThrow()
        }
        val htmlErr = htmlAttempt.exceptionOrNull()
        if (htmlErr is DuckDuckGoChallengeException) {
            throw htmlErr
        }
        throw IllegalStateException(
            "WebView web: ${mainErr?.message?.take(80) ?: "failed"}; " +
                "html: ${htmlErr?.message?.take(80) ?: "failed"}"
        )
    }

    private suspend fun runWebViewScrape(
        appContext: Context,
        url: String,
        timeoutMs: Long,
        modeLabel: String,
    ): WebSearchResult {
        val result = withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main.immediate) {
                executeWebViewOnMain(appContext, url, modeLabel)
            }
        }
        return result ?: throw IllegalStateException("Timed out waiting for DuckDuckGo ($modeLabel)")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun executeWebViewOnMain(
        appContext: Context,
        targetUrl: String,
        modeLabel: String,
    ): WebSearchResult = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        var webView: WebView? = null
        var settled = false
        var pollRunnable: Runnable? = null
        var mainFrameHttpErrorCode: Int? = null
        var mainFrameLoadError: String? = null
        var pageStartedAt = 0L
        var challengeChecksSeen = 0

        fun cleanup() {
            pollRunnable?.let { mainHandler.removeCallbacks(it) }
            pollRunnable = null
            val wv = webView
            webView = null
            if (wv != null) {
                runCatching {
                    wv.stopLoading()
                    wv.webViewClient = WebViewClient()
                    wv.loadUrl("about:blank")
                    wv.clearHistory()
                    wv.onPause()
                    wv.destroy()
                }
            }
        }

        fun completeWith(result: WebSearchResult) {
            if (settled) return
            settled = true
            runCatching { CookieManager.getInstance().flush() }
            cleanup()
            if (cont.isActive) cont.resume(result)
        }

        fun failWith(error: Throwable) {
            if (settled) return
            settled = true
            cleanup()
            if (cont.isActive) cont.resumeWithException(error)
        }

        cont.invokeOnCancellation {
            mainHandler.post {
                settled = true
                cleanup()
            }
        }

        try {
            val wv = WebView(appContext)
            webView = wv

            runCatching {
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(wv, false)
                }
            }

            val cleanUa = buildCleanMobileUserAgent(appContext)
            wv.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                setGeolocationEnabled(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                loadsImagesAutomatically = false
                blockNetworkImage = true
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                if (!cleanUa.isNullOrBlank()) {
                    userAgentString = cleanUa
                }
            }

            // Realistic offscreen viewport so Chromium doesn't throttle JS or switch to broken tiny layout.
            wv.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            )
            wv.layout(0, 0, 1080, 1920)
            wv.onResume()

            var checkDomRunnable: Runnable? = null
            fun scheduleNextPoll() {
                if (settled) return
                pollRunnable?.let { mainHandler.removeCallbacks(it) }
                val next = checkDomRunnable ?: return
                pollRunnable = next
                mainHandler.postDelayed(next, POLL_INTERVAL_MS)
            }

            fun checkDom() {
                if (settled) return
                val currentWv = webView ?: return
                currentWv.evaluateJavascript(EXTRACT_RESULTS_JS) { raw ->
                    if (settled) return@evaluateJavascript
                    val payload = decodeEvalJsonObject(raw)
                    if (payload == null) {
                        scheduleNextPoll()
                        return@evaluateJavascript
                    }
                    val status = payload.optString("status")
                    val results = payload.optJSONArray("results")
                    val instantAnswer = payload.optString("instantAnswer").trim()

                    if (status == "ok" && results != null && results.length() > 0) {
                        val parsed = buildResultFromJson(results, instantAnswer)
                        if (parsed != null) {
                            completeWith(parsed)
                            return@evaluateJavascript
                        }
                    }

                    if (status == "challenge") {
                        challengeChecksSeen += 1
                        val elapsed = System.currentTimeMillis() - pageStartedAt
                        // Wait briefly once in case an invisible JS check clears automatically.
                        if (challengeChecksSeen >= 3 || elapsed >= 3_500L) {
                            failWith(
                                DuckDuckGoChallengeException(
                                    "DuckDuckGo asked for a human verification (CAPTCHA) on your current network/VPN. " +
                                        "Tap Verify DuckDuckGo below to clear it once, or switch VPN/network."
                                )
                            )
                            return@evaluateJavascript
                        }
                    }

                    val httpErr = mainFrameHttpErrorCode
                    if (httpErr != null && httpErr >= 400 && (results == null || results.length() == 0)) {
                        val elapsed = System.currentTimeMillis() - pageStartedAt
                        if (elapsed >= 1_200L) {
                            if (httpErr == 403 || httpErr == 202 || httpErr == 429) {
                                failWith(
                                    DuckDuckGoChallengeException(
                                        "DuckDuckGo returned HTTP $httpErr (verification check) on your current network/VPN. " +
                                            "Tap Verify DuckDuckGo below to clear it once."
                                    )
                                )
                            } else {
                                failWith(IllegalStateException("HTTP $httpErr"))
                            }
                            return@evaluateJavascript
                        }
                    }

                    scheduleNextPoll()
                }
            }
            checkDomRunnable = Runnable { checkDom() }

            wv.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return true
                    val scheme = uri.scheme?.lowercase().orEmpty()
                    if (scheme != "https" && scheme != "http") return true
                    val host = uri.host?.lowercase().orEmpty()
                    // Keep headless navigation strictly inside DuckDuckGo.
                    return !(host == "duckduckgo.com" || host.endsWith(".duckduckgo.com"))
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    if (pageStartedAt == 0L) pageStartedAt = System.currentTimeMillis()
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (settled) return
                    if (mainFrameLoadError != null) {
                        failWith(IllegalStateException(mainFrameLoadError))
                        return
                    }
                    checkDom()
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?,
                ) {
                    if (request?.isForMainFrame == true && errorResponse != null && errorResponse.statusCode >= 400) {
                        mainFrameHttpErrorCode = errorResponse.statusCode
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true) {
                        mainFrameLoadError = error?.description?.toString()?.take(120) ?: "Network error"
                    }
                }
            }

            pageStartedAt = System.currentTimeMillis()
            wv.loadUrl(targetUrl)
            // Start polling shortly after navigation begins so SPA hydration finishes quickly.
            mainHandler.postDelayed({ checkDom() }, 1_100L)
        } catch (e: Throwable) {
            failWith(e)
        }
    }

    private fun decodeEvalJsonObject(raw: String?): JSONObject? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching {
            val unwrapped = JSONTokener(raw).nextValue() as? String ?: return null
            JSONObject(unwrapped)
        }.getOrNull()
    }

    private fun buildResultFromJson(
        arr: org.json.JSONArray,
        instantAnswer: String,
    ): WebSearchResult? {
        val sources = mutableListOf<WebSource>()
        val lines = mutableListOf<String>()

        if (instantAnswer.isNotBlank()) {
            lines.add("Direct answer: ${instantAnswer.replace(WHITESPACE_REGEX, " ").take(450)}")
        }

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawHref = item.optString("url").trim()
            val url = unwrapDuckDuckGoUrl(rawHref) ?: continue
            if (!isOrganicHttpUrl(url)) continue
            if (sources.any { it.uri == url }) continue

            val title = item.optString("title").replace(WHITESPACE_REGEX, " ").trim()
                .ifBlank { hostLabel(url) }
                .take(75)
            val snippet = item.optString("snippet").replace(WHITESPACE_REGEX, " ").trim().take(320)
            sources.add(WebSource(title = title.take(48), uri = url))
            lines.add(
                if (snippet.isNotBlank()) "• $title ($url): $snippet"
                else "• $title ($url)"
            )
            if (sources.size >= MAX_RESULTS) break
        }

        if (sources.isEmpty() && instantAnswer.isBlank()) return null
        return WebSearchResult(
            summary = lines.joinToString("\n").take(2400),
            sources = sources,
            providerLabel = "DuckDuckGo",
        )
    }

    fun unwrapDuckDuckGoUrl(rawHref: String): String? {
        val trimmed = rawHref.trim()
        if (trimmed.isBlank()) return null
        val full = if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
        if ("duckduckgo.com/l/" in full && "uddg=" in full) {
            val encodedTarget = full.substringAfter("uddg=").substringBefore("&")
            return runCatching { URLDecoder.decode(encodedTarget, "UTF-8") }.getOrNull()
        }
        return full
    }

    private fun isOrganicHttpUrl(uri: String): Boolean {
        if (!uri.startsWith("https://", ignoreCase = true) && !uri.startsWith("http://", ignoreCase = true)) {
            return false
        }
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return false
        val host = parsed.host?.lowercase().orEmpty()
        if (host.isBlank()) return false
        if (host == "duckduckgo.com" || host.endsWith(".duckduckgo.com")) {
            val path = parsed.path.orEmpty()
            if (path.contains("y.js") || uri.contains("ad_provider=")) return false
            if (path.isBlank() || path == "/" || path.startsWith("/html")) return false
        }
        return true
    }

    private fun hostLabel(uri: String): String =
        runCatching { URL(uri).host.removePrefix("www.") }.getOrDefault("Source")

    /**
     * Extracts DuckDuckGo Instant Answer + organic results across BOTH modern React SERP
     * (`duckduckgo.com/?q=...`) and lightweight server-rendered `/html/`.
     */
    val EXTRACT_RESULTS_JS: String = """
        (function() {
            try {
                function clean(s) {
                    return (s || '').replace(/\s+/g, ' ').trim();
                }
                var out = [];
                var seen = {};
                function pushResult(title, url, snippet) {
                    url = clean(url);
                    title = clean(title);
                    snippet = clean(snippet);
                    if (!url || !title || seen[url]) return;
                    if (url.indexOf('http') !== 0 && url.indexOf('//') !== 0) return;
                    if (url.indexOf('duckduckgo.com/y.js') !== -1 || url.indexOf('ad_provider=') !== -1) return;
                    seen[url] = true;
                    out.push({ title: title, url: url, snippet: snippet });
                }

                // 1) Modern DuckDuckGo React SERP (desktop & mobile).
                var modernCards = document.querySelectorAll('article[data-testid="result"], li[data-layout="organic"] article, [data-testid="mainline"] li[data-layout="organic"]');
                for (var i = 0; i < modernCards.length; i++) {
                    var card = modernCards[i];
                    var a = card.querySelector('a[data-testid="result-title-a"]') || card.querySelector('h2 a[href]');
                    if (!a) continue;
                    var href = a.getAttribute('href') || '';
                    var snipEl = card.querySelector('[data-result="snippet"]') || card.querySelector('[data-testid="result-snippet"]');
                    var snippet = snipEl ? snipEl.innerText : '';
                    if (!snippet) {
                        var spans = card.querySelectorAll('span');
                        var longest = '';
                        for (var s = 0; s < spans.length; s++) {
                            var txt = clean(spans[s].innerText);
                            if (txt.length > longest.length && txt.length >= 35 && txt !== clean(a.innerText)) {
                                longest = txt;
                            }
                        }
                        snippet = longest;
                    }
                    pushResult(a.innerText, href, snippet);
                    if (out.length >= 6) break;
                }

                // 2) Classic DuckDuckGo /html/ SERP.
                if (out.length === 0) {
                    var htmlCards = document.querySelectorAll('.result, .results_links');
                    for (var j = 0; j < htmlCards.length; j++) {
                        var row = htmlCards[j];
                        if (row.className && (row.className.indexOf('result--ad') !== -1 || row.className.indexOf('result--no-result') !== -1)) continue;
                        var link = row.querySelector('a.result__a');
                        if (!link) continue;
                        var snip = row.querySelector('.result__snippet');
                        pushResult(link.innerText, link.getAttribute('href') || '', snip ? snip.innerText : '');
                        if (out.length >= 6) break;
                    }
                }

                // 3) Instant answer / zero-click box (great for festival dates & quick facts).
                var zci = document.querySelector('[data-testid="zci-answer"], .zci__result, [data-testid="about_module"], .module--about');
                var instantAnswer = zci ? clean(zci.innerText).slice(0, 480) : '';

                if (out.length > 0) {
                    return JSON.stringify({ status: 'ok', results: out, instantAnswer: instantAnswer });
                }

                var bodyText = (document.body ? document.body.innerText : '').toLowerCase();
                var htmlLower = (document.documentElement ? document.documentElement.innerHTML : '').toLowerCase();
                var isChallenge =
                    htmlLower.indexOf('anomaly-modal') !== -1 ||
                    htmlLower.indexOf('cc-anomaly') !== -1 ||
                    htmlLower.indexOf('challenge-form') !== -1 ||
                    bodyText.indexOf('bots use duckduckgo') !== -1 ||
                    bodyText.indexOf('select all squares containing') !== -1 ||
                    bodyText.indexOf('please complete the following challenge') !== -1;

                if (isChallenge) {
                    return JSON.stringify({ status: 'challenge', results: [], instantAnswer: '' });
                }
                return JSON.stringify({ status: 'pending', results: [], instantAnswer: instantAnswer });
            } catch (e) {
                return JSON.stringify({ status: 'error', message: String(e), results: [] });
            }
        })();
    """.trimIndent()
}
