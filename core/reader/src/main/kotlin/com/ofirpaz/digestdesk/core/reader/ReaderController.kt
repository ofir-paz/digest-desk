package com.ofirpaz.digestdesk.core.reader

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.ofirpaz.digestdesk.core.designsystem.Palette
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** How the reader's web view is locked down. Separate so it can be checked in a unit test. */
internal object ReaderWebViewConfig {
    @SuppressLint("SetJavaScriptEnabled")
    fun apply(settings: WebSettings) {
        settings.javaScriptEnabled = true            // the edition's charts need it
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.setGeolocationEnabled(false)
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.mediaPlaybackRequiresUserGesture = true
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        // Text size is applied through CSS (so maths, sized in ex, scales with it), never through the system.
        settings.textZoom = 100
    }
}

/**
 * Owns the reader's WebView and talks to the page. Call everything on the main thread.
 *
 * The page lives at an address that exists only inside the app. Every request it makes is answered
 * from the app's own assets, fonts or (decrypted in memory) editions. Anything else is refused, no
 * navigation is ever allowed, and the page can only send the small set of messages in [ReaderEvent].
 *
 * Commands are remembered and replayed, in a fixed order, whenever a fresh page comes up, so a restarted
 * web view process or a recreated view comes back looking the same.
 */
public class ReaderController(
    private val editionHtml: (String) -> String?,
    private val debuggable: Boolean = false,
) {
    private val _events = MutableSharedFlow<ReaderEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    public val events: SharedFlow<ReaderEvent> = _events.asSharedFlow()

    private val _scroll = MutableSharedFlow<Int>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Vertical scroll movement in pixels: positive while the page moves up (reading down). For hiding bars. */
    public val scrollDeltas: SharedFlow<Int> = _scroll.asSharedFlow()

    private var webView: WebView? = null
    private var shellReady = false
    private var backgroundColor: Int = 0xFFFFFFFF.toInt()

    // Latest value of each setting, replayed in this order when a page comes up.
    private val remembered = linkedMapOf<String, String>()
    private val order = listOf("theme", "insets", "fontSize", "measure", "helpers", "load", "extras")

    public fun setTheme(palette: Palette) {
        backgroundColor = 0xFF000000.toInt() or palette.bg
        webView?.setBackgroundColor(backgroundColor)
        remember("theme", ReaderScript.setTheme(ReaderTheme.cssVars(palette)))
    }

    public fun setFontSize(px: Float): Unit = remember("fontSize", ReaderScript.setFontSize(px))

    public fun setMeasure(css: String): Unit = remember("measure", ReaderScript.setMeasure(css))

    /** Safe-area insets in dp (CSS pixels). The page pads its text by these. */
    public fun setInsets(top: Float, bottom: Float, left: Float, right: Float): Unit =
        remember("insets", ReaderScript.setInsets(top, bottom, left, right))

    /** Shows an edition. [anchor] is where to put the reader. [nav] fills the older/newer buttons at the end. */
    public fun load(id: String, anchor: ReaderAnchor? = null, nav: ReaderNav? = null) {
        remember("load", ReaderScript.load(id, anchor, nav))
    }

    public fun setNav(nav: ReaderNav?): Unit = run(ReaderScript.setNav(nav))

    public fun scrollToBlock(index: Int): Unit = run(ReaderScript.scrollToBlock(index))

    /** What the app knows about the open edition: saved papers, quiz answers, feedback. Kept and replayed. */
    public fun setExtras(extras: kotlinx.serialization.json.JsonObject): Unit = remember("extras", ReaderScript.setExtras(extras))

    /** Reading helper settings. Kept and replayed. */
    public fun setHelpers(helpers: kotlinx.serialization.json.JsonObject): Unit = remember("helpers", ReaderScript.setHelpers(helpers))

    /** The sentences from the reading line to the end, for read aloud. Empty if the page isn't ready. */
    public fun sentences(onResult: (List<String>) -> Unit) {
        val view = webView
        if (!shellReady || view == null) return onResult(emptyList())
        view.evaluateJavascript(ReaderScript.SENTENCES) { raw ->
            onResult(
                try {
                    // The result is the page's JSON string, itself encoded as a JSON string.
                    val inner = kotlinx.serialization.json.Json.parseToJsonElement(raw).jsonPrimitive.content
                    kotlinx.serialization.json.Json.parseToJsonElement(inner).jsonArray.map { it.jsonPrimitive.content.take(4_000) }
                } catch (_: Exception) {
                    emptyList()
                },
            )
        }
    }

    public fun speakAt(index: Int): Unit = run(ReaderScript.speakAt(index))

    public fun speakEnd(): Unit = run(ReaderScript.SPEAK_END)

    private fun remember(key: String, script: String) {
        remembered[key] = script
        run(script)
    }

    private fun run(script: String) {
        if (shellReady) webView?.evaluateJavascript(script, null)
    }

    private fun replay() {
        order.forEach { key -> remembered[key]?.let { webView?.evaluateJavascript(it, null) } }
    }

    /** Builds the WebView. Used by [ReaderWebView]; call [release] when the view goes away. */
    @SuppressLint("RequestFocusInTouchMode")
    internal fun createWebView(context: Context): WebView {
        release()
        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain(ReaderOrigin.HOST)
            .setHttpAllowed(false)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context.applicationContext))
            .addPathHandler("/fonts/", FontPathHandler(context.applicationContext.resources))
            .addPathHandler("/edition/", EditionPathHandler(editionHtml))
            .build()

        val view = WebView(context)
        webView = view
        shellReady = false
        view.setBackgroundColor(backgroundColor)
        view.overScrollMode = android.view.View.OVER_SCROLL_IF_CONTENT_SCROLLS
        view.isVerticalScrollBarEnabled = true
        view.isHorizontalScrollBarEnabled = false
        ReaderWebViewConfig.apply(view.settings)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(view.settings, false)   // the page has its own dark theme
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(view.settings, false)           // no lookups to a third party
        }
        WebView.setWebContentsDebuggingEnabled(debuggable)

        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                if (!ReaderOrigin.isAllowed(url.scheme, url.host)) return forbidden()
                return assetLoader.shouldInterceptRequest(url) ?: notFound()
            }

            // The page never navigates. Links are handled by the page and passed to the app as messages.
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean = true

            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                shellReady = false
                _events.tryEmit(ReaderEvent.RendererGone)
                return true   // handled: the app survives and rebuilds the reader
            }
        }

        view.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY -> _scroll.tryEmit(scrollY - oldScrollY) }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(view, "DeskBridge", setOf(ReaderOrigin.ORIGIN)) { _, message, origin, isMainFrame, _ ->
                // Compare scheme and host, not the text of the origin, which can differ by a trailing slash.
                if (!isMainFrame || !ReaderOrigin.isAllowed(origin.scheme, origin.host) || message.type != WebMessageCompat.TYPE_STRING) {
                    return@addWebMessageListener
                }
                val event = message.data?.let(ReaderEvents::parse) ?: return@addWebMessageListener
                if (event is ReaderEvent.ShellReady) {
                    shellReady = true
                    replay()
                }
                _events.tryEmit(event)
            }
            view.loadUrl(ReaderOrigin.SHELL_URL)
        } else {
            _events.tryEmit(ReaderEvent.Failed(null, "web view too old"))
        }
        return view
    }

    /** Stops the page's timers while the app is in the background. */
    public fun pause() {
        webView?.onPause()
    }

    public fun resume() {
        webView?.onResume()
    }

    /** Tears the view down. Safe to call twice. */
    public fun release() {
        val view = webView ?: return
        webView = null
        shellReady = false
        view.setOnScrollChangeListener(null)
        (view.parent as? ViewGroup)?.removeView(view)
        view.stopLoading()
        view.destroy()
    }
}
