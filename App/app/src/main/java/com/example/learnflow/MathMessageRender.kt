package com.example.learnflow

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.math.ceil

/**
 * Renders one AI message into one WebView.
 *
 * The WebView loads a small shell page (assets/renderer/message.html) ONCE. Every render() afterwards
 * only injects new, already-sanitized HTML through LF.setContent(), so recycled ViewHolders never reload
 * MathJax. Each render gets a generation token; late results (conversion or MathJax) for a message that
 * has since been replaced by RecyclerView recycling are discarded on both the Kotlin and the JS side.
 *
 * Public API is unchanged: MathMessageRenderer(context, webView) and render(message).
 */
class MathMessageRenderer(
    private val context: Context,
    private val webView: WebView
) {

    private val appContext: Context = context.applicationContext

    private val assetLoader: WebViewAssetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(appContext))
        .build()

    private var generation = 0L
    private var shellLoaded = false
    private var lastMessage: String? = null
    private var heightKey: String? = null
    private var pendingToken = 0L
    private var pendingContent: RenderedContent? = null

    init {
        configureWebView()
        webView.loadUrl(SHELL_URL)
    }

    /** Renders [message] (Markdown + LaTeX + HTML as produced by the backend). Call from the main thread. */
    fun render(message: String) {
        if (message == lastMessage) return
        lastMessage = message

        val token = ++generation
        val key = "${appContext.resources.displayMetrics.widthPixels}#${message.hashCode()}#${message.length}"
        heightKey = key

        // Reuse a known height immediately so the list does not jump while the page renders.
        applyHeight(heightCache.get(key) ?: ViewGroup.LayoutParams.WRAP_CONTENT)

        val cached = contentCache.get(message)
        if (cached != null) {
            deliver(token, cached)
            return
        }

        // Do not leave the previous (recycled) message visible while the new one is converted.
        if (shellLoaded) runJs("LF.clear()")

        worker.execute {
            val rendered = try {
                AiMarkdownPipeline.convert(message)
            } catch (t: Throwable) {
                Log.e(TAG, "Markdown conversion failed, falling back to plain text", t)
                fallbackContent(message)
            }
            contentCache.put(message, rendered)
            mainHandler.post {
                if (token == generation) deliver(token, rendered)
            }
        }
    }

    /** Optional: call when the owning screen is destroyed and the WebView is already detached from its parent. */
    fun destroy() {
        generation++
        webView.removeJavascriptInterface(BRIDGE_NAME)
        webView.stopLoading()
        webView.destroy()
    }

    // ---------------------------------------------------------------- delivery

    private fun deliver(token: Long, content: RenderedContent) {
        if (!shellLoaded) {
            pendingToken = token
            pendingContent = content
            return
        }
        val js = "LF.setContent(" + token + "," + JSONObject.quote(content.html) + "," + content.hasMath + ")"
        runJs(js)
    }

    private fun onShellLoaded() {
        shellLoaded = true
        val content = pendingContent
        val token = pendingToken
        pendingContent = null
        if (content != null && token == generation) deliver(token, content)
    }

    private fun runJs(script: String) {
        webView.evaluateJavascript(script, null)
    }

    private fun applyHeight(px: Int) {
        val lp = webView.layoutParams ?: return
        if (lp.height != px) {
            lp.height = px
            webView.layoutParams = lp
        }
    }

    private fun fallbackContent(message: String): RenderedContent {
        val escaped = message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return RenderedContent("<div class=\"plain\">$escaped</div>", false)
    }

    // ---------------------------------------------------------------- WebView setup

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun configureWebView() {
        // WebView.setBackgroundColor only affects the page canvas; the bubble drawable set in XML stays.
        webView.setBackgroundColor(Color.TRANSPARENT)
        webView.isVerticalScrollBarEnabled = false
        webView.isHorizontalScrollBarEnabled = false
        webView.overScrollMode = View.OVER_SCROLL_NEVER

        webView.settings.apply {
            javaScriptEnabled = true // required for MathJax; only our own asset page + sanitized HTML is loaded
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = 100
            useWideViewPort = true
            loadWithOverviewMode = false
        }

        webView.addJavascriptInterface(Bridge(), BRIDGE_NAME)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val uri = request?.url ?: return null
                return assetLoader.shouldInterceptRequest(uri)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                openExternally(request?.url)
                return true // the message page itself never navigates
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null && url.startsWith(SHELL_URL)) onShellLoaded()
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                // Returning true keeps the app alive. The WebView is unusable afterwards; a new ViewHolder
                // (and therefore a new WebView) is created the next time the list needs one.
                Log.e(TAG, "WebView render process gone (crashed=${detail?.didCrash()})")
                shellLoaded = false
                return true
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                if (consoleMessage != null) {
                    Log.d(TAG, "JS: ${consoleMessage.message()} (${consoleMessage.sourceId()}:${consoleMessage.lineNumber()})")
                }
                return true
            }

            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                result?.cancel()
                return true
            }

            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                result?.cancel()
                return true
            }

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean {
                result?.cancel()
                return true
            }
        }
    }

    private fun openExternally(uri: Uri?) {
        if (uri == null) return
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https" && scheme != "mailto") return
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "No activity can open $uri", e)
        }
    }

    // ---------------------------------------------------------------- JS -> Kotlin bridge

    /** Only reachable from our own asset page; the sanitized AI HTML contains no script. */
    private inner class Bridge {

        @JavascriptInterface
        fun onHeight(token: Double, cssHeight: Double) {
            mainHandler.post {
                if (token.toLong() != generation) return@post // stale result from a recycled binding
                val px = ceil(cssHeight * appContext.resources.displayMetrics.density).toInt().coerceAtLeast(1)
                heightKey?.let { heightCache.put(it, px) }
                applyHeight(px)
            }
        }

        @JavascriptInterface
        fun copyText(text: String?) {
            if (text == null) return
            mainHandler.post {
                val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("LearnFlow code", text))
            }
        }
    }

    companion object {
        private const val TAG = "MathMessageRenderer"
        private const val BRIDGE_NAME = "LearnFlow"
        private const val SHELL_URL = "https://appassets.androidplatform.net/assets/renderer/message.html"

        private val mainHandler = Handler(Looper.getMainLooper())

        private val worker = Executors.newFixedThreadPool(2) { runnable ->
            Thread(runnable, "learnflow-render").apply { isDaemon = true }
        }

        private val contentCache = LruCache<String, RenderedContent>(48)
        private val heightCache = LruCache<String, Int>(256)
    }
}