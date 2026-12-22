package com.aditya.adfreetube.ui

import android.annotation.SuppressLint
import android.view.KeyEvent
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.app.Dialog
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aditya.adfreetube.remote.PhoneServer

/** YouTube's own iframe player, with TV remote controls and no native JS bridge. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun EmbeddedPlayer(url: String, startMs: Long = 0, onStep: ((Int) -> Unit)? = null, onExit: () -> Unit) {
    val id = PhoneServer.videoId(url)
    if (id == null || !id.matches(Regex("[A-Za-z0-9_-]{11}"))) {
        CenterMessage("Invalid video link. Press Back to return.")
        return
    }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val step = rememberUpdatedState(onStep)
    val exit = rememberUpdatedState(onExit)
    DisposableEffect(context, lifecycle, id, startMs) {
        // Keep the browser's hardware surface outside the animated Compose screen.
        val dialog = Dialog(context, android.R.style.Theme_Material_NoActionBar_Fullscreen)
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        val web = WebView(context)
        dialog.setContentView(web)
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
                setOnKeyListener { _, code, event ->
                    val action = when (code) {
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ->
                            "p.getPlayerState()===1?p.pauseVideo():p.playVideo()"
                        KeyEvent.KEYCODE_MEDIA_PLAY -> "p.playVideo()"
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> "p.pauseVideo()"
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> "p.seekTo(Math.max(0,p.getCurrentTime()-10),true)"
                        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "p.seekTo(p.getCurrentTime()+10,true)"
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                            val move = step.value ?: return@setOnKeyListener false
                            if (event.action == KeyEvent.ACTION_DOWN) move(if (code == KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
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
                        playerVars:{origin:'$origin',playsinline:1,controls:1,autoplay:1,start:${startMs.coerceAtLeast(0)/1000}},
                        events:{onReady:function(e){e.target.playVideo()}}});
                    }
                    </script><script src="https://www.youtube.com/iframe_api" onerror="failed()"></script>"""
                loadDataWithBaseURL("$origin/", html, "text/html", "UTF-8", null)
                post { requestFocus() }
            }
        onDispose {
            lifecycle.removeObserver(observer)
            dialog.dismiss()
            web.stopLoading()
            web.destroy()
        }
    }
}
