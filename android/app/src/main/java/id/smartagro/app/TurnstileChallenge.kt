package id.smartagro.app

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

private val TURNSTILE_KEY = Regex("^[A-Za-z0-9_-]{8,128}$")
private val TURNSTILE_ACTION = Regex("^[A-Za-z0-9_-]{1,32}$")
private const val TURNSTILE_ORIGIN = "https://live.smart-agro-demo.pages.dev"

internal class TurnstileBridge(private val deliver: (String?) -> Unit) {
    @JavascriptInterface fun onToken(token: String) { deliver(token.trim().takeIf { it.isNotEmpty() && it.length <= 2048 }) }
    @JavascriptInterface fun onClear() { deliver(null) }
}

internal fun turnstileHtml(siteKey: String, action: String): String {
    require(TURNSTILE_KEY.matches(siteKey) && TURNSTILE_ACTION.matches(action)) { "Invalid Turnstile configuration." }
    return """
        <!doctype html>
        <html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <style>html,body{margin:0;padding:0;background:transparent;display:flex;justify-content:center;align-items:center;min-height:68px;overflow:hidden}</style>
        <script src="https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit" async defer onload="init()"></script>
        <script>
        var wid = null;
        function init(){
          if(!window.turnstile || wid !== null) return;
          wid = window.turnstile.render('#cf',{
            sitekey:'$siteKey',
            action:'$action',
            theme:'auto',
            callback:function(t){ TaneTurnstile.onToken(t); },
            'expired-callback':function(){ TaneTurnstile.onClear(); },
            'error-callback':function(){ TaneTurnstile.onClear(); }
          });
        }
        window.__taneReset = function(){
          TaneTurnstile.onClear();
          if(window.turnstile && wid !== null){ try { window.turnstile.reset(wid); } catch(e){} }
        };
        </script></head><body><div id="cf"></div></body></html>
    """.trimIndent()
}

/** Optional Cloudflare Turnstile WebView widget for email auth. Renders nothing when [siteKey] is blank. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TurnstileChallenge(
    siteKey: String,
    action: String,
    resetKey: Int,
    onToken: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cleanKey = siteKey.trim()
    if (!TURNSTILE_KEY.matches(cleanKey) || !TURNSTILE_ACTION.matches(action)) return
    val latestOnToken by rememberUpdatedState(onToken)
    val webViewRef = remember { arrayOfNulls<WebView>(1) }
    val html = remember(cleanKey, action) { turnstileHtml(cleanKey, action) }

    LaunchedEffect(resetKey) {
        if (resetKey > 0) {
            latestOnToken(null)
            webViewRef[0]?.evaluateJavascript("window.__taneReset && window.__taneReset();", null)
        }
    }
    DisposableEffect(cleanKey, action) {
        onDispose {
            webViewRef[0]?.let { view ->
                view.removeJavascriptInterface("TaneTurnstile")
                view.destroy()
            }
            webViewRef[0] = null
        }
    }
    AndroidView(
        modifier = modifier.fillMaxWidth().height(74.dp),
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val host = request?.url?.host ?: return true
                        return host != "challenges.cloudflare.com" && host != "live.smart-agro-demo.pages.dev"
                    }
                }
                addJavascriptInterface(TurnstileBridge { token -> post { latestOnToken(token) } }, "TaneTurnstile")
                loadDataWithBaseURL(TURNSTILE_ORIGIN, html, "text/html", "UTF-8", null)
                webViewRef[0] = this
            }
        },
        update = { view ->
            if (view.tag != action) {
                view.tag = action
                latestOnToken(null)
                view.loadDataWithBaseURL(TURNSTILE_ORIGIN, html, "text/html", "UTF-8", null)
            }
        },
    )
}
