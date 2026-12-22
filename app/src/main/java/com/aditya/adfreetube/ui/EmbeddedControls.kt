package com.aditya.adfreetube.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.webkit.WebView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.FrameLayout
import android.view.KeyEvent
import android.graphics.Typeface
import com.aditya.adfreetube.R
import android.content.res.ColorStateList
import coil.load
import com.aditya.adfreetube.data.formatDuration
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Video
import org.json.JSONArray

/** Remote-friendly controls below the iframe, hosted in the same accelerated window. */
internal class EmbeddedControls(
    private val web: WebView,
    private val video: Video?,
    private val choices: List<Video>,
    private val pick: (Video) -> Unit,
) : LinearLayout(web.context) {
    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
    private val heading = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }
    private val row = LinearLayout(context)
    private val time = TextView(context).apply {
        setTextColor(Color.LTGRAY)
        textSize = 14f
        setPadding(dp(12), 0, 0, 0)
    }
    private val progress = SeekBar(context).apply {
        max = 1000
        thumbTintList = ColorStateList.valueOf(Color.WHITE)
        setPadding(dp(6), 0, dp(6), 0)
        contentDescription = "Seek ten seconds left or right"
        setOnFocusChangeListener { _, focused -> thumb.alpha = if (focused) 255 else 180 }
        setOnKeyListener { _, key, event ->
            val delta = when (key) {
                KeyEvent.KEYCODE_DPAD_LEFT -> -10
                KeyEvent.KEYCODE_DPAD_RIGHT -> 10
                else -> return@setOnKeyListener false
            }
            if (event.action == KeyEvent.ACTION_DOWN) {
                web.evaluateJavascript("window.player?.seekTo?.(Math.max(0,player.getCurrentTime()+($delta)),true)", null)
            }
            true
        }
        progressTintList = ColorStateList.valueOf(Color.rgb(255, 45, 45))
        progressBackgroundTintList = ColorStateList.valueOf(Color.DKGRAY)
    }
    private val scroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        isFocusable = false
        addView(row)
    }
    private var submenu = false
    private var revision = 0

    init {
        orientation = VERTICAL
        visibility = GONE
        setPadding(dp(20), dp(10), dp(20), dp(12))
        setBackgroundColor(Color.rgb(15, 15, 15))
        addView(LinearLayout(context).apply {
            addView(heading, LayoutParams(0, -2, 1f))
            addView(time)
        })
        addView(progress, LayoutParams(-1, dp(20)))
        addView(scroll)
    }

    private val hide = Runnable { close() }

    fun onRemoteInput() {
        removeCallbacks(hide)
        if (!submenu) postDelayed(hide, 8000)
    }

    private val refresh = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || visibility != VISIBLE) return
            val pageId = revision
            web.evaluateJavascript("(function(){const p=window.player;return p?.getDuration?[p.getCurrentTime(),p.getDuration(),p.getPlayerState()]:[]})()") { json ->
                if (pageId != revision || !isAttachedToWindow) return@evaluateJavascript
                val values = runCatching { JSONArray(json) }.getOrNull() ?: return@evaluateJavascript
                val duration = values.optLong(1, 0)
                val position = values.optLong(0, 0)
                if (duration > 0 && video?.isLive != true) {
                    time.text = "${formatDuration(position).ifEmpty { "0:00" }} / ${formatDuration(duration)}"
                    progress.progress = (position * 1000 / duration).toInt()
                } else time.text = if (video?.isLive == true) "LIVE" else ""
                if (!submenu && values.length() == 3) {
                    val playing = values.optInt(2) == 1
                    (row.getChildAt(0) as? TextView)?.apply {
                        text = if (playing) "Pause" else "Play"
                        icon(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
                    }
                }
            }
            postDelayed(this, 1000)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(refresh)
        removeCallbacks(hide)
        super.onDetachedFromWindow()
    }

    private fun TextView.icon(resource: Int) {
        if (tag == resource) return
        tag = resource
        val image = context.getDrawable(resource)?.mutate() ?: return
        image.setBounds(0, 0, dp(20), dp(20))
        image.setTint(currentTextColor)
        compoundDrawablePadding = dp(6)
        setCompoundDrawables(image, null, null, null)
    }

    private fun button(label: String, iconId: Int = 0, preview: Video? = null, click: () -> Unit) {
        val item = TextView(context).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            maxLines = if (preview != null) 2 else 1
            ellipsize = TextUtils.TruncateAt.END
            val pad = dp(if (preview == null) 14 else 6)
            setPadding(pad, 0, pad, 0)
            if (iconId != 0) icon(iconId)
        }
        val target = if (preview == null) item else LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            addView(FrameLayout(context).apply {
                background = GradientDrawable().apply { cornerRadius = dp(7).toFloat(); setColor(Color.DKGRAY) }
                clipToOutline = true
                addView(ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    load(preview.thumbnail) { size(dp(184), dp(102)) }
                }, FrameLayout.LayoutParams(-1, -1))
                if (preview.durationSec > 0 || preview.isLive) addView(TextView(context).apply {
                    text = if (preview.isLive) "LIVE" else formatDuration(preview.durationSec)
                    textSize = 11f
                    setTextColor(Color.WHITE)
                    setBackgroundColor(if (preview.isLive) Color.RED else 0xDD000000.toInt())
                    setPadding(dp(4), dp(1), dp(4), dp(1))
                }, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.BOTTOM).apply {
                    setMargins(0, 0, dp(5), dp(5))
                })
            }, LayoutParams(-1, dp(102)))
            addView(item, LayoutParams(-1, dp(42)))
        }
        target.apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener { click() }
            fun paintFocus(active: Boolean) {
                item.setTextColor(if (active) Color.BLACK else Color.WHITE)
                item.compoundDrawables[0]?.setTint(item.currentTextColor)
                background = GradientDrawable().apply {
                    cornerRadius = dp(if (preview == null) 22 else 10).toFloat()
                    setColor(if (active) Color.WHITE else if (preview != null) Color.TRANSPARENT else Color.rgb(39, 39, 39))
                }
            }
            paintFocus(false)
            setOnFocusChangeListener { _, active -> paintFocus(active) }
        }
        row.addView(target, LayoutParams(if (preview != null) dp(190) else -2, dp(if (preview != null) 150 else 40)).apply {
            setMargins(0, dp(3), dp(8), 0)
        })
        if (row.childCount == 1) target.requestFocus()
    }

    private fun page(title: String, nested: Boolean = true) {
        revision++
        submenu = nested
        progress.visibility = if (nested || video?.isLive == true) GONE else VISIBLE
        visibility = VISIBLE
        web.isFocusable = false
        heading.text = title
        row.removeAllViews()
        scroll.scrollTo(0, 0)
        removeCallbacks(refresh)
        post(refresh)
        onRemoteInput()
    }

    private fun close() {
        revision++
        visibility = GONE
        removeCallbacks(refresh)
        removeCallbacks(hide)
        web.isFocusable = true
        web.requestFocus()
    }

    fun back() = if (submenu) showMenu() else close()

    fun browseDown(): Boolean {
        if (submenu || progress.hasFocus() || choices.isEmpty()) return false
        showMenu(true)
        return true
    }

    private fun command(js: String) {
        web.evaluateJavascript("{const p=window.player;if(p?.playVideo){$js;}}", null)
        close()
    }

    fun showMenu(browse: Boolean = false) {
        if (browse && choices.isNotEmpty()) {
            page("More videos")
            choices.take(40).forEachIndexed { index, v ->
                button(v.title.ifBlank { "Video ${index + 1}" }, preview = v) { pick(v) }
            }
            return
        }
        page(video?.title?.takeIf { it.isNotBlank() } ?: "Playback controls", false)
        button("Pause", android.R.drawable.ic_media_pause) { command("p.getPlayerState()===1?p.pauseVideo():p.playVideo()") }
        if (choices.isNotEmpty()) {
            button("Next", android.R.drawable.ic_media_next) { pick(choices.first()) }
            button("More videos", android.R.drawable.arrow_down_float) { showMenu(true) }
        }
        button("Settings", R.drawable.player_gear) { settings() }
        if (video != null && video.title.isNotBlank()) {
            button(if (video.url in History.liked) "Unlike" else "Like") {
                History.liked.toggle(video)
                close()
            }
            button(if (video.url in History.watchLater) "Remove from Watch later" else "Watch later") {
                History.watchLater.toggle(video)
                close()
            }
        }
        button("Close") { close() }
    }

    private fun settings() {
        page("Settings  •  Video quality is automatic")
        button("Mute / Unmute") { command("p.isMuted()?p.unMute():p.mute()") }
        button("Restart video") { command("p.seekTo(0,true);p.playVideo()") }
        val pageId = revision
        web.evaluateJavascript("window.player?.getAvailablePlaybackRates?.()") { result ->
            if (revision != pageId) return@evaluateJavascript
            val rates = runCatching { JSONArray(result) }.getOrNull() ?: return@evaluateJavascript
            for (i in 0 until rates.length()) {
                val rate = rates.optDouble(i)
                if (rate in 0.25..4.0) button("${rate}×") { command("p.setPlaybackRate($rate)") }
            }
        }
    }
}
