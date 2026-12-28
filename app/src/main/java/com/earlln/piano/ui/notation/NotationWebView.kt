package com.earlln.piano.ui.notation

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject

/** What a tap on the drawn score landed on. */
sealed interface NotationTarget {
    data class Note(val id: String) : NotationTarget
    data class Harmony(val measure: Int, val ordinal: Int) : NotationTarget
    data class Words(val measure: Int, val ordinal: Int) : NotationTarget
    data class KeySignature(val measure: Int) : NotationTarget
    data class Measure(val measure: Int) : NotationTarget

    /** The same target as the drawing page names it. */
    fun toJson(): JSONObject = when (this) {
        is Note -> JSONObject().put("kind", "note").put("id", id)
        is Harmony -> JSONObject().put("kind", "harm").put("measure", "m$measure").put("ordinal", ordinal)
        is Words -> JSONObject().put("kind", "dir").put("measure", "m$measure").put("ordinal", ordinal)
        is KeySignature -> JSONObject().put("kind", "keySig").put("measure", "m$measure")
        is Measure -> JSONObject().put("kind", "measure").put("measure", "m$measure")
    }

    companion object {
        fun parse(json: String): NotationTarget? = runCatching {
            val o = JSONObject(json)
            val measure = o.optString("measure").removePrefix("m").toIntOrNull()
            when (o.optString("kind")) {
                "note" -> o.optString("id").takeIf { it.isNotEmpty() }?.let { Note(it) }
                "harm" -> measure?.let { Harmony(it, o.optInt("ordinal")) }
                "dir" -> measure?.let { Words(it, o.optInt("ordinal")) }
                "keySig" -> measure?.let { KeySignature(it) }
                "measure" -> measure?.let { Measure(it) }
                else -> null
            }
        }.getOrNull()
    }
}

/**
 * A handle on the drawing page, for what the screen asks of it beyond drawing: making the
 * sound of the score and marking what plays. Calls made before the page is up do nothing.
 */
class NotationPage {
    internal var view: WebView? = null
    internal var ready = false
    /** Called when the sound started by the page has played to its end. */
    var onPlayEnd: (() -> Unit)? = null

    /** Runs [js] in the page; [result] gets its value as JSON ("null" if none, or no page). */
    fun run(js: String, result: ((String) -> Unit)? = null) {
        val v = view
        if (v == null || !ready) {
            result?.invoke("null")
            return
        }
        v.evaluateJavascript(js) { result?.invoke(it ?: "null") }
    }
}

/**
 * A score drawn by Verovio inside a WebView, from the page bundled in the app's assets; it
 * works offline. [xml] is drawn about the view's width at [zoom]; [selection] is coloured;
 * the measures in [problems] are outlined; taps come back through [onTap] (null: nothing).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun NotationWebView(
    xml: String,
    zoom: Float,
    selection: NotationTarget?,
    problems: List<Int>,
    onTap: (NotationTarget?) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
    keepScroll: Boolean = true,
    page: NotationPage? = null,
    startMeasure: Int? = null,
    onRendered: () -> Unit = {},
) {
    val rendered by rememberUpdatedState(onRendered)
    val tap by rememberUpdatedState(onTap)
    val error by rememberUpdatedState(onError)
    var ready by remember { mutableStateOf(false) }
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val bridge = remember { NotationBridge(appContext) }
    bridge.readyListener = { ready = true }
    bridge.tapListener = { tap(NotationTarget.parse(it)) }
    bridge.errorListener = { error(it) }
    bridge.renderedListener = { rendered() }
    bridge.playEndListener = { page?.onPlayEnd?.invoke() }
    var webView by remember { mutableStateOf<WebView?>(null) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.setSupportZoom(false)
                // The piano is played by the page itself, when play is pressed in the app.
                settings.mediaPlaybackRequiresUserGesture = false
                // Nothing to fetch: links and pages other than our own are not followed.
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest) = true

                    // The high-quality piano's notes, from the app's own files.
                    override fun shouldInterceptRequest(view: WebView, request: android.webkit.WebResourceRequest) =
                        PianoPack.serve(context, request.url.toString())
                }
                addJavascriptInterface(bridge, "Notation")
                loadUrl("file:///android_asset/notation/notation.html")
                webView = this
                page?.view = this
            }
        },
    )

    DisposableEffect(Unit) {
        onDispose {
            page?.view = null
            page?.ready = false
            webView?.removeJavascriptInterface("Notation")
            webView?.destroy()
            webView = null
        }
    }

    // Drawing again only when what is drawn changes; selection alone is just recoloured.
    LaunchedEffect(ready) { page?.ready = ready }
    LaunchedEffect(ready, xml, zoom, problems) {
        val view = webView ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        val opts = JSONObject()
            .put("start", startMeasure?.let { "m$it" } ?: JSONObject.NULL)
            .put("zoom", zoom.toDouble())
            .put("keepScroll", keepScroll)
            .put("problems", JSONArray(problems.map { "m$it" }))
        selection?.let { opts.put("selection", it.toJson()) }
        view.evaluateJavascript("EP.render(${JSONObject.quote(xml)}, $opts)", null)
    }
    LaunchedEffect(ready, selection) {
        val view = webView ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        view.evaluateJavascript("EP.select(${selection?.toJson() ?: "null"}, true)", null)
    }
    LaunchedEffect(ready, startMeasure) {
        val view = webView ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        view.evaluateJavascript("EP.markStart(${startMeasure?.let { JSONObject.quote("m$it") } ?: "null"})", null)
    }
}

/** What the drawing page calls back; JavaScript calls arrive off the main thread. */
class NotationBridge(private val context: android.content.Context) {
    private val main = Handler(Looper.getMainLooper())
    var readyListener: () -> Unit = {}
    var tapListener: (String) -> Unit = {}
    var errorListener: (String) -> Unit = {}
    var renderedListener: () -> Unit = {}
    var playEndListener: () -> Unit = {}

    @JavascriptInterface
    fun onReady() {
        main.post { readyListener() }
    }

    @JavascriptInterface
    fun onRendered(pages: Int) {
        main.post { renderedListener() }
    }

    /** The high-quality piano's manifest, or "" if it is not downloaded. */
    @JavascriptInterface
    fun pianoPack(): String = PianoPack.manifest(context)

    @JavascriptInterface
    fun onPlayEnd() {
        main.post { playEndListener() }
    }

    @JavascriptInterface
    fun onTap(json: String) {
        main.post { tapListener(json) }
    }

    @JavascriptInterface
    fun onError(message: String) {
        main.post { errorListener(message) }
    }
}
