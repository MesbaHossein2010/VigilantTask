package com.example.ui.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.DuckDuckGoWebViewSearch
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Interactive one-time verification dialog shown ONLY if DuckDuckGo asks for a human CAPTCHA
 * check on the user's current network/VPN. It shares the exact same [CookieManager] store as
 * [DuckDuckGoWebViewSearch], so completing the check saves DuckDuckGo's trust cookie for
 * future silent background searches.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DuckDuckGoVerifyDialog(
    onVerified: () -> Unit,
    onDismiss: () -> Unit,
) {
    var verified by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    val handler = remember { Handler(Looper.getMainLooper()) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            handler.removeCallbacksAndMessages(null)
            activeWebView?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.webViewClient = WebViewClient()
                    wv.loadUrl("about:blank")
                    wv.destroy()
                }
            }
            activeWebView = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .testTag("ddg_verify_dialog"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = if (verified) Icons.Rounded.CheckCircle else Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = if (verified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (verified) "DuckDuckGo verified!" else "Verify DuckDuckGo",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Complete the check once to unlock background searches.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("ddg_verify_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close verification",
                        )
                    }
                }

                if (isLoading && !verified) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            val targetWebView = this
                            activeWebView = targetWebView
                            runCatching {
                                CookieManager.getInstance().apply {
                                    setAcceptCookie(true)
                                    setAcceptThirdPartyCookies(targetWebView, false)
                                }
                            }
                            val cleanUa = DuckDuckGoWebViewSearch.buildCleanMobileUserAgent(ctx)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                loadsImagesAutomatically = true
                                blockNetworkImage = false
                                allowFileAccess = false
                                allowContentAccess = false
                                setGeolocationEnabled(false)
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                if (!cleanUa.isNullOrBlank()) {
                                    userAgentString = cleanUa
                                }
                            }

                            fun pollVerified(view: WebView?) {
                                if (verified || view == null) return
                                view.evaluateJavascript(DuckDuckGoWebViewSearch.EXTRACT_RESULTS_JS) { raw ->
                                    if (verified) return@evaluateJavascript
                                    val status = if (raw.isNullOrBlank() || raw == "null") {
                                        ""
                                    } else {
                                        runCatching {
                                            val unwrapped = JSONTokener(raw).nextValue() as? String ?: return@runCatching ""
                                            JSONObject(unwrapped).optString("status")
                                        }.getOrDefault("")
                                    }
                                    if (status == "ok") {
                                        verified = true
                                        runCatching { CookieManager.getInstance().flush() }
                                        handler.postDelayed({ onVerified() }, 650L)
                                    } else {
                                        handler.postDelayed({ pollVerified(view) }, 750L)
                                    }
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val uri = request?.url ?: return true
                                    val scheme = uri.scheme?.lowercase().orEmpty()
                                    if (scheme != "https" && scheme != "http") return true
                                    val host = uri.host?.lowercase().orEmpty()
                                    return !(host == "duckduckgo.com" || host.endsWith(".duckduckgo.com"))
                                }

                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: android.graphics.Bitmap?,
                                ) {
                                    isLoading = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    pollVerified(view)
                                }
                            }
                            loadUrl("https://duckduckgo.com/?q=today+date&ia=web")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("ddg_verify_cancel_button"),
                    ) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            runCatching { CookieManager.getInstance().flush() }
                            onVerified()
                        },
                        modifier = Modifier.testTag("ddg_verify_done_button"),
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}
