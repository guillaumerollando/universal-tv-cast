package com.rollandostudio.universaltvcast.browser

import android.app.Activity
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.rollandostudio.universaltvcast.cast.Media
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream

/**
 * Retrouve la vidéo d'une page sans la montrer, comme le navigateur du téléphone quand on reprend un épisode : la
 * page est chargée dans une WebView invisible, sa vidéo lancée dans la page (son coupé) pour que le site la charge,
 * et le [VideoSniffer] repère son adresse. Sert à « Reprendre » une vidéo de site sur la télé (l'adresse gardée a
 * souvent expiré : jeton, signature). Rien trouvé (page protégée, lecteur qui exige un vrai appui) : null.
 */
object PageResolver {
    private const val TAG = "TvCastResolve"

    /** Coupe le son de tout lecteur de la page avant qu'il ne démarre (la recherche ne doit jamais s'entendre). */
    private const val MUTE = """(function(){try{var p=HTMLMediaElement.prototype;if(p.__tvcastMuted)return;p.__tvcastMuted=true;
var play=p.play;p.play=function(){try{this.muted=true;this.volume=0}catch(e){}return play.apply(this,arguments)}}catch(e){}})()"""

    suspend fun find(activity: Activity, pageUrl: String, timeoutMs: Long = 25_000): Media? = withContext(Dispatchers.Main) {
        AdBlock.load(activity)
        val sniffer = VideoSniffer()
        val web = WebView(activity)
        // Attachée à la fenêtre (certains lecteurs ne démarrent pas sinon), mais invisible et derrière tout.
        val root = activity.window.decorView as ViewGroup
        web.alpha = 0f
        root.addView(web, 0, ViewGroup.LayoutParams(640, 360))
        var site: String? = AdBlock.site(Uri.parse(pageUrl).host)
        try {
            web.settings.apply {
                javaScriptEnabled = true; domStorageEnabled = true; mediaPlaybackRequiresUserGesture = false
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
            web.addJavascriptInterface(sniffer.Bridge(), "TvCastBridge")
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) runCatching {
                WebViewCompat.addDocumentStartJavaScript(web, MUTE, setOf("*"))
                WebViewCompat.addDocumentStartJavaScript(web, VideoSniffer.SCRIPT, setOf("*"))
            }
            web.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (AdBlock.isAd(request.url, site)) return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    sniffer.inspect(request)
                    return null
                }
                // Pas d'appli externe, pas de saut vers un autre site (pub qui remplace la page).
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val u = request.url
                    if (u.scheme != "http" && u.scheme != "https") return true
                    return request.isForMainFrame && !request.isRedirect && AdBlock.site(u.host) != site
                }
                override fun onPageStarted(view: WebView, u: String, favicon: android.graphics.Bitmap?) {
                    if (u.startsWith("http")) { sniffer.pageUrl = u; site = AdBlock.site(Uri.parse(u).host) }
                    view.evaluateJavascript(MUTE, null)
                }
                override fun onPageFinished(view: WebView, u: String) {
                    view.evaluateJavascript(MUTE, null)
                    view.evaluateJavascript(VideoSniffer.SCRIPT, null)
                }
            }
            web.webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, title: String?) { if (!title.isNullOrBlank()) sniffer.pageTitle = title }
            }
            sniffer.pageUrl = pageUrl
            web.loadUrl(pageUrl)
            val start = SystemClock.uptimeMillis()
            var nudgeAt = start + 2000
            var seenAt = 0L
            while (SystemClock.uptimeMillis() - start < timeoutMs) {
                delay(400)
                val now = SystemClock.uptimeMillis()
                // Beaucoup de lecteurs ne chargent la vidéo qu'à la lecture : on la lance dans la page (son coupé).
                if (now >= nudgeAt) { web.evaluateJavascript(VideoSniffer.NUDGE, null); nudgeAt = now + 2500 }
                if (sniffer.drm) { Log.i(TAG, "page protégée (DRM) : ${Uri.parse(pageUrl).host}"); return@withContext null }
                val best = sniffer.found.value.firstOrNull { !it.short && !it.silent } ?: continue
                // Une seconde de patience : la liste complète (toutes les qualités) arrive souvent juste après.
                if (seenAt == 0L) { seenAt = now; continue }
                if (now - seenAt < 1000) continue
                Log.i(TAG, "vidéo retrouvée en ${(now - start) / 1000} s : ${best.host}")
                return@withContext best.toMedia(sniffer)
            }
            Log.i(TAG, "pas de vidéo repérée sur ${Uri.parse(pageUrl).host}")
            null
        } finally {
            runCatching { web.stopLoading(); web.loadUrl("about:blank") }
            root.removeView(web)
            web.destroy()
        }
    }
}
