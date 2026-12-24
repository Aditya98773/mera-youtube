package com.aditya.adfreetube.ui

import android.annotation.SuppressLint
import android.view.KeyEvent
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentDialog
import android.view.WindowManager
import android.view.View
import android.widget.FrameLayout
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.FeedSettings
import org.json.JSONArray
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aditya.adfreetube.remote.PhoneServer

/** YouTube's own iframe player, with TV remote controls and no native JS bridge. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun EmbeddedPlayer(url: String, startMs: Long = 0, onStep: ((Int) -> Unit)? = null,
    video: Video? = null, choices: List<Video> = emptyList(), onPick: (Video) -> Unit = {}, onExit: () -> Unit, queued: Boolean = false) {
    val id = PhoneServer.videoId(url)
    if (id == null || !id.matches(Regex("[A-Za-z0-9_-]{11}"))) {
        CenterMessage("Invalid video link. Press Back to return.")
        return
    }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val step = rememberUpdatedState(onStep)
    val exit = rememberUpdatedState(onExit)
    val pick = rememberUpdatedState(onPick)
    DisposableEffect(context, lifecycle, id, startMs) {
        // Keep the browser's hardware surface outside the animated Compose screen.
        val dialog = ComponentDialog(context, android.R.style.Theme_Material_NoActionBar_Fullscreen)
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        val web = WebView(context)
        val seek = History.seekSeconds
        val shorts = onStep != null
        val controls = EmbeddedControls(web, video, choices) { pick.value(it) }
        val layout = FrameLayout(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            addView(web, FrameLayout.LayoutParams(-1, -1))
            addView(controls, FrameLayout.LayoutParams(-1, -1))
        }
        dialog.setContentView(layout)
        dialog.setOnCancelListener { exit.value() }
        dialog.show()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    web.evaluateJavascript("window.player?.pauseVideo?.()", null)
                    web.onPause()
                }
                Lifecycle.Event.ON_RESUME -> web.onResume()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        var recorded = false
        var played = 0L
        var length = 0L
        var advanced = false
        val saveProgress = object : Runnable {
            override fun run() {
                if (video == null || video.isLive || !web.isAttachedToWindow) return
                web.evaluateJavascript("(function(){const p=window.player;return p?.getDuration?[p.getCurrentTime(),p.getDuration(),p.getPlayerState()]:[]})()") { raw ->
                    if (!web.isAttachedToWindow) return@evaluateJavascript
                    val data = runCatching { JSONArray(raw) }.getOrNull() ?: return@evaluateJavascript
                    val position = data.optLong(0, 0)
                    val duration = data.optLong(1, 0)
                    val state = data.optInt(2, -1)
                    if (state == 1 && position > 0 && duration > 0) {
                        played += 5
                        length = duration
                        if (!recorded && video.title.isNotBlank()) {
                            History.addWatched(video.copy(durationSec = duration))
                            recorded = true
                        }
                        History.savePosition(url, position * 1000, duration * 1000)
                    } else if (state == 0 && !advanced && recorded && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        advanced = true
                        History.savePosition(url, duration * 1000, duration * 1000)
                        if ((queued || History.autoplay) && controls.visibility != View.VISIBLE) choices.firstOrNull()?.let { pick.value(it) }
                    }
                }
                web.postDelayed(this, 5000)
            }
        }
        web.postDelayed(saveProgress, 5000)
            web.apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                keepScreenOn = true
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mediaPlaybackRequiresUserGesture = false
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                        request.isForMainFrame || request.url.scheme != "https"
                }
                // Chromium consumes D-pad events before a WebView key listener on some TVs.
                dialog.setOnKeyListener { _, code, event ->
                    if (controls.visibility == View.VISIBLE) {
                        controls.onRemoteInput()
                        if (code == KeyEvent.KEYCODE_DPAD_DOWN && event.action == KeyEvent.ACTION_DOWN && controls.browseDown()) return@setOnKeyListener true
                        if (code != KeyEvent.KEYCODE_BACK) return@setOnKeyListener false
                        if (event.action == KeyEvent.ACTION_UP) controls.back()
                        return@setOnKeyListener true
                    }
                    val action = when (code) {
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MENU -> {
                            if (event.action == KeyEvent.ACTION_UP) controls.showMenu()
                            return@setOnKeyListener true
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ->
                            "p.getPlayerState()===1?p.pauseVideo():p.playVideo()"
                        KeyEvent.KEYCODE_MEDIA_PLAY -> "p.playVideo()"
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> "p.pauseVideo()"
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> "p.seekTo(Math.max(0,p.getCurrentTime()-$seek),true)"
                        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "p.seekTo(p.getCurrentTime()+$seek,true)"
                        KeyEvent.KEYCODE_MEDIA_NEXT -> {
                            if (event.action == KeyEvent.ACTION_UP) step.value?.invoke(1) ?: choices.firstOrNull()?.let { pick.value(it) }
                            return@setOnKeyListener true
                        }
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                            val move = step.value
                            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                                if (move != null) move(if (code == KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
                                else controls.showMenu(code == KeyEvent.KEYCODE_DPAD_DOWN && choices.isNotEmpty())
                            }
                            return@setOnKeyListener true
                        }
                        else -> return@setOnKeyListener false
                    }
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        evaluateJavascript("{const p=window.player;if(p?.playVideo){$action;}}", null)
                    }
                    true
                }
                val origin = "https://${context.packageName}"
                val html = """<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
                    <style>html,body{width:100%;height:100%;overflow:hidden;background:black;color:white;text-align:center;font:20px sans-serif;margin:0}
                    #video{position:absolute;inset:0;width:100%;height:100%;display:block;border:0}</style>
                    <div id="video">Loading YouTube…</div>
                    <script>
                    function failed(){document.getElementById('video').textContent='Could not load YouTube. Press Back to return.'}
                    function onYouTubeIframeAPIReady(){
                      window.player=new YT.Player('video',{videoId:'$id',
                        playerVars:{origin:'$origin',playsinline:1,controls:1,autoplay:1,start:${startMs.coerceAtLeast(0)/1000},
                          loop:${if (shorts) 1 else 0},${if (shorts) "playlist:'$id'," else ""}cc_load_policy:${if (History.captions) 1 else 0}},
                        events:{onReady:function(e){e.target.setPlaybackRate(${History.defaultSpeed});e.target.playVideo()}}});
                    }
                    setTimeout(function(){if(!window.player?.getPlayerState)failed()},25000);
                    </script><script src="https://www.youtube.com/iframe_api" onerror="failed()"></script>"""
                loadDataWithBaseURL("$origin/", html, "text/html", "UTF-8", null)
                post { requestFocus() }
            }
        onDispose {
            if (video != null) FeedSettings.viewed(video, played, length)
            web.removeCallbacks(saveProgress)
            lifecycle.removeObserver(observer)
            dialog.dismiss()
            web.stopLoading()
            web.destroy()
        }
    }
}
