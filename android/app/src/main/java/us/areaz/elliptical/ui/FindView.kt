package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/** YouTube's own site, to find any other video. Opening one there brings it to the ride instead. */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
class FindView(context: Context, back: () -> Unit, private val found: (String) -> Unit) : FrameLayout(context) {
    private var site: WebView? = null

    init {
        with(context) {
            setBackgroundColor(PAPER); isClickable = true
            addView(button("Back", 30, CARD, INK, 38) { if (!goBack()) back() }, box(40, 16, 150, 76))
            addView(label(44, INK, true, "Find a video"), box(222, 28, 500, 60))
            addView(button("Search", 30, CARD, INK, 38) { visit(START) }, box(1630, 16, 180, 76))
        }
    }

    private fun visit(page: String) { open(); site?.loadUrl(page) }

    /** Signing in happens on Google's own page. The app sees none of it, and Android keeps the session. */
    fun open() {
        if (site != null) return
        site = WebView(context).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            setInitialScale(150)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                    if (r.isForMainFrame && take(r.url.toString())) return true
                    val h = r.url.host ?: ""
                    return r.isForMainFrame && (r.url.scheme != "https" || SITES.none { h == it || h.endsWith(".$it") })
                }
                // The site changes pages without loading them.
                override fun doUpdateVisitedHistory(v: WebView, url: String, again: Boolean) { take(url) }
                override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { removeView(v); v.destroy(); if (site === v) site = null; return true }
            }
            loadUrl(START)
        }.also { addView(it, context.box(110, 108, 1700, 860)) }
    }

    private fun take(url: String): Boolean {
        val id = video(url) ?: return false
        post { if (site != null) { close(); found(id) } }
        return true
    }

    fun goBack() = site?.let { if (it.canGoBack()) { it.goBack(); true } else false } ?: false
    fun close() { CookieManager.getInstance().flush(); site?.let { it.stopLoading(); removeView(it); it.destroy() }; site = null }

    companion object {
        private const val START = "https://m.youtube.com/results?search_query=elliptical+workout"
        private val SITES = listOf("youtube.com", "youtu.be", "google.com")
        private val ID = Regex("[?&]v=([A-Za-z0-9_-]{11})(?:[&#]|$)|/shorts/([A-Za-z0-9_-]{11})(?:[?#/]|$)")
        /** The video a YouTube address is about, if any. */
        fun video(url: String): String? = if (!url.contains("/watch") && !url.contains("/shorts/")) null else ID.find(url)?.let { m -> m.groupValues.drop(1).first { it.isNotEmpty() } }
    }
}
