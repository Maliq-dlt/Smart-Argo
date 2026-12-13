package id.smartagro.app

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

private val TURNSTILE_KEY = Regex("^[A-Za-z0-9_-]{8,128}$")
private val TURNSTILE_ACTION = Regex("^[A-Za-z0-9_-]{1,32}$")
private const val TURNSTILE_ORIGIN = "https://live.smart-agro-demo.pages.dev"

internal class TurnstileBridge(private val deliver: (String?) -> Unit, private val ask: (Boolean) -> Unit = {},
                               private val fail: () -> Unit = {}) {
    @JavascriptInterface fun onToken(token: String) { deliver(token.trim().takeIf { it.isNotEmpty() && it.length <= 2048 }) }
    @JavascriptInterface fun onClear() { deliver(null) }
    @JavascriptInterface fun onAsk(asking: Boolean) { ask(asking) }
    @JavascriptInterface fun onFail() { fail() }
}

/** With no answer from Cloudflare by then (offline, a blocked script, a check that keeps failing), say so and offer a retry. */
internal const val TURNSTILE_PATIENCE_MS = 20_000L

private enum class CheckPhase { Waiting, Interactive, Retry, Passed }

/**
 * What a navigation inside the Turnstile WebView may do. Cloudflare's WebView requirements: the challenge's frames must
 * reach challenges.cloudflare.com, about:blank and about:srcdoc. Links the widget shows (Privacy, Terms) open in the
 * browser instead of replacing the widget; anything else is stopped.
 */
internal enum class TurnstileNav { Load, Browser, Block }

internal fun turnstileNavigation(url: String?, mainFrame: Boolean): TurnstileNav {
    if (!mainFrame) return TurnstileNav.Load
    val uri = runCatching { java.net.URI(url ?: return TurnstileNav.Block) }.getOrNull() ?: return TurnstileNav.Block
    return when {
        uri.scheme == "about" && (uri.schemeSpecificPart == "blank" || uri.schemeSpecificPart == "srcdoc") -> TurnstileNav.Load
        uri.scheme != "https" -> TurnstileNav.Block
        uri.host == "challenges.cloudflare.com" || uri.host == java.net.URI(TURNSTILE_ORIGIN).host -> TurnstileNav.Load
        else -> TurnstileNav.Browser
    }
}

internal fun turnstileHtml(siteKey: String, action: String, dark: Boolean = false): String {
    require(TURNSTILE_KEY.matches(siteKey) && TURNSTILE_ACTION.matches(action)) { "Invalid Turnstile configuration." }
    return """
        <!doctype html>
        <html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <style>html,body{margin:0;padding:0;background:transparent;display:flex;justify-content:center;align-items:center;min-height:68px;overflow:hidden}</style>
        <script src="https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit&onload=init" defer></script>
        <script>
        var wid = null;
        function init(){
          if(!window.turnstile || wid !== null) return;
          wid = window.turnstile.render('#cf',{
            sitekey:'$siteKey',
            action:'$action',
            theme:'${if (dark) "dark" else "light"}',
            'refresh-expired':'auto',
            appearance:'interaction-only',
            'before-interactive-callback':function(){ TaneTurnstile.onAsk(true); },
            'after-interactive-callback':function(){ TaneTurnstile.onAsk(false); },
            callback:function(t){ TaneTurnstile.onToken(t); },
            'expired-callback':function(){ TaneTurnstile.onClear(); },
            'error-callback':function(code){ console.warn('turnstile ' + code); TaneTurnstile.onClear(); TaneTurnstile.onFail(); }
          });
        }
        </script></head><body><div id="cf"></div></body></html>
    """.trimIndent()
}

/**
 * Optional Cloudflare Turnstile WebView widget for email auth. Renders nothing when [siteKey] is blank.
 *
 * The check runs out of sight (Maliq 12 Des: apps rarely show a captcha): a one-line note says it is running, and the
 * widget only opens, with a soft cue, when Cloudflare wants the person to tick its box. The server requires the token,
 * so the widget itself stays.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TurnstileChallenge(
    siteKey: String,
    action: String,
    resetKey: Int,
    onToken: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The widget takes the app's appearance; WebView's own prefers-color-scheme does not follow Tane's setting.
    val dark = palette.dark
    val cleanKey = siteKey.trim()
    if (!TURNSTILE_KEY.matches(cleanKey) || !TURNSTILE_ACTION.matches(action)) return
    val latestOnToken by rememberUpdatedState(onToken)
    val html = remember(cleanKey, action, dark) { turnstileHtml(cleanKey, action, dark) }
    val context = LocalContext.current
    val still = LocalReducedMotion.current
    var retry by remember { mutableIntStateOf(0) }
    // Start a fresh wait for each form, theme, submission or retry. Keep the same WebView mounted.
    val request = remember(html, resetKey, retry) { Any() }
    var phase by remember(request) { mutableStateOf(CheckPhase.Waiting) }
    val open by animateFloatAsState(if (phase == CheckPhase.Interactive) 1f else 0f,
        if (still) snap() else Motion.liquid(), label = "Turnstile")

    LaunchedEffect(request, phase) {
        if (phase == CheckPhase.Waiting) {
            delay(TURNSTILE_PATIENCE_MS)
            if (phase == CheckPhase.Waiting) phase = CheckPhase.Retry
        }
    }

    Column(modifier.fillMaxWidth()) {
        val status = Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }
        when (phase) {
            CheckPhase.Retry -> Row(status.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Pemeriksaan belum selesai. Periksa koneksi.", Modifier.weight(1f),
                    style = T.footnote, color = palette.secondary)
                PlainButton("Coba lagi", { retry++ })
            }
            CheckPhase.Waiting -> Text("Memeriksa keamanan secara otomatis…", status,
                style = T.footnote, color = palette.secondary)
            else -> Unit
        }
        // Keep 1 dp while hidden so the automatic check can run.
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(1.dp + 73.dp * open).graphicsLayer { alpha = open },
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    // Turnstile runs in a third-party frame inside this page.
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
                            when (turnstileNavigation(request?.url?.toString(), request?.isForMainFrame ?: true)) {
                                TurnstileNav.Load -> false
                                TurnstileNav.Browser -> { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request!!.url)) }; true }
                                TurnstileNav.Block -> true
                            }
                    }
                }
            },
            update = { view ->
                if (view.tag !== request) {
                    // Ignore messages still queued by the previous page or delivered after dismissal.
                    fun current(block: () -> Unit) { view.post { if (view.tag === request) block() } }
                    view.tag = request
                    latestOnToken(null)
                    view.addJavascriptInterface(TurnstileBridge(
                        deliver = { token -> current {
                            phase = if (token == null) CheckPhase.Waiting else CheckPhase.Passed
                            latestOnToken(token)
                        } },
                        ask = { visible -> current {
                            if (visible && phase != CheckPhase.Interactive) {
                                UiSounds.play(context, UiSounds.Cue.Open)
                                phase = CheckPhase.Interactive
                            } else if (!visible && phase == CheckPhase.Interactive) phase = CheckPhase.Waiting
                        } },
                        fail = { current { latestOnToken(null); phase = CheckPhase.Retry } },
                    ), "TaneTurnstile")
                    view.loadDataWithBaseURL(TURNSTILE_ORIGIN, html, "text/html", "UTF-8", null)
                }
            },
            onRelease = { view ->
                view.tag = null
                view.removeJavascriptInterface("TaneTurnstile")
                view.destroy()
            },
        )
    }
}
