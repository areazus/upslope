package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import us.areaz.elliptical.TAG

/** YouTube's own player, streaming [video]. Nothing may be drawn over it.
 * It starts at [from] seconds. [heard] gets where it has got to, in seconds, twice a second. */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
class Player(context: Context, private val video: String, private val from: Int, private val heard: (at: Double, state: Int) -> Unit, private val trouble: (why: String, again: Boolean) -> Unit) : WebView(context) {
    private var up = false
    private var wanted = false
    private var gone = false
    /** Before it first plays, its clock says nothing. */
    private var begun = false
    private var told = ""

    init {
        require(video.matches(Regex("[A-Za-z0-9_-]{11}"))) { "not a video: $video" }
        setBackgroundColor(Color.BLACK)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        // So YouTube knows a rider who signed in on the search page.
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        addJavascriptInterface(Ears(), "app")
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean { if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) Log.w(TAG, "player: ${m.message().take(200)}"); return true }
        }
        webViewClient = object : WebViewClient() {
            // Links out of the player go nowhere: there is a ride on.
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.isForMainFrame
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { Log.e(TAG, "the player died, crashed=${d.didCrash()}"); gone = true; trouble("The video stopped.", true); return true }
        }
        // YouTube asks apps to say who they are this way.
        loadDataWithBaseURL("https://${context.packageName}/", PAGE.replace("VIDEO", video).replace("FROM", from.toString()), "text/html", "utf-8", null)
    }

    fun play(on: Boolean) {
        if (on == wanted) return
        wanted = on
        if (up && !gone) evaluateJavascript(if (on) "p.playVideo()" else "p.pauseVideo()", null)
    }

    /** For checks from adb. */
    fun seek(s: Int) { if (up && !gone) evaluateJavascript("p.seekTo($s,true)", null) }

    fun close() { if (!gone) { stopLoading(); loadUrl("about:blank") }; destroy() }

    private inner class Ears {
        @JavascriptInterface fun ready() { post { up = true; if (wanted) evaluateJavascript("p.playVideo()", null) } }
        @JavascriptInterface fun at(seconds: Double, state: Int, id: String) { post {
            val now = "$state $id"
            if (now != told) { told = now; Log.i(TAG, "player: state $state at ${seconds.toInt()} s, video $id") }
            // Another video, an advert or a suggestion, says nothing about this one.
            if (id != video) return@post
            if (state == PLAYING) begun = true
            if (begun && !gone && state in ENDED..2) heard(seconds, state)
        } }
        @JavascriptInterface fun error(code: Int) { post { Log.w(TAG, "player error $code"); trouble(if (code == 101 || code == 150) "Its owner only lets it play on YouTube itself." else "The video can't be played ($code).", code == 5) } }
        /** YouTube turns captions on by itself. They go off once, so the rider's own CC button still works after that. */
        @JavascriptInterface fun hushed() { Log.i(TAG, "player: captions off") }
        @JavascriptInterface fun offline() { post { trouble("Can't reach YouTube. Check the Wi-Fi.", true) } }
    }

    companion object {
        const val PLAYING = 1; const val ENDED = 0
        private const val PAGE = """<!DOCTYPE html><html><head><meta name="referrer" content="strict-origin-when-cross-origin"><style>html,body,#v{margin:0;width:100%;height:100%;background:#000;overflow:hidden;border:0}</style></head><body><div id="v"></div><script>
var p,quiet=false;function hush(){if(quiet)return;try{if((p.getOptions()||[]).indexOf('captions')<0)return;quiet=true;p.setOption('captions','track',{});p.unloadModule('captions');app.hushed()}catch(e){}}
function onYouTubeIframeAPIReady(){p=new YT.Player('v',{videoId:'VIDEO',playerVars:{playsinline:1,rel:0,fs:0,start:FROM,origin:location.origin},events:{onReady:function(){app.ready()},onApiChange:hush,onError:function(e){app.error(e.data)}}});
setInterval(function(){if(p&&p.getCurrentTime)app.at(p.getCurrentTime()||0,p.getPlayerState(),(p.getVideoData&&p.getVideoData().video_id)||'')},500)}</script><script src="https://www.youtube.com/iframe_api" onerror="app.offline()"></script></body></html>"""
    }
}
