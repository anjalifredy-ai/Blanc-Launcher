package net.kdt.pojavlaunch.aerix.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import net.kdt.pojavlaunch.aerix.feed.Video
import net.kdt.pojavlaunch.aerix.ui.pressClickable

/**
 * One YouTube page kept alive outside any screen. The full-screen player and the small docked player both show this same
 * WebView, so leaving Music or Feed does not stop the video. Only the video element is shown; the controls are ours.
 */
object YtHost {
    var video by mutableStateOf<Video?>(null); private set
    var full by mutableStateOf(false)
    var playing by mutableStateOf(false); private set
    var pos by mutableStateOf(0f); private set
    var dur by mutableStateOf(0f); private set
    var status by mutableStateOf(""); private set
    private var web: WebView? = null
    private var wrapper: MutableContextWrapper? = null

    // Hides everything on the YouTube page except the video and stretches the video over the whole view.
    private const val CLEAN = """(function(){var v=document.querySelector('video');if(!v)return 'none';
if(!window.__blanc){window.__blanc=1;var s=document.createElement('style');
s.textContent='html,body{overflow:hidden!important;background:#000!important}video{position:fixed!important;top:0!important;left:0!important;width:100vw!important;height:100vh!important;z-index:2147483646!important;object-fit:contain!important;background:#000!important}';
document.head.appendChild(s);}
if(v.muted||v.volume===0){v.muted=false;v.volume=1;}
var mb=document.querySelector('.ytp-unmute,.unmute-button,[aria-label*="nmute"]');if(mb&&!window.__um){window.__um=1;try{mb.click();}catch(e){}}
return (v.currentTime||0)+'|'+(v.duration||0)+'|'+(v.paused?1:0)+'|'+(v.readyState||0);})()"""

    @SuppressLint("SetJavaScriptEnabled")
    fun webView(ctx: Context): WebView {
        web?.let { w -> wrapper?.baseContext?.let { } ; return w }
        val wr = MutableContextWrapper(ctx.applicationContext); wrapper = wr
        return WebView(wr).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.mediaPlaybackRequiresUserGesture = false
            setBackgroundColor(android.graphics.Color.BLACK); setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                    val h = request?.url?.host ?: return true
                    val ok = listOf("youtube.com", "google.com", "gstatic.com", "ytimg.com", "googlevideo.com", "googleapis.com", "ggpht.com", "doubleclick.net").any { h == it || h.endsWith(".$it") }
                    val scheme = request.url.scheme
                    return !ok || (scheme != "https" && scheme != "http")
                }
                override fun onPageFinished(view: WebView?, url: String?) { status = "" }
            }
        }.also { web = it }
    }

    fun play(ctx: Context, v: Video) {
        val w = webView(ctx)
        video = v; full = true; playing = false; pos = 0f; dur = 0f; status = "Loading…"
        w.loadUrl("https://m.youtube.com/watch?v=" + v.id)
    }

    /** Called about twice a second while something is loaded: keeps the page clean and reads the video state. */
    fun poll() {
        val w = web ?: return
        w.evaluateJavascript(CLEAN) { r ->
            val t = r?.trim('"') ?: return@evaluateJavascript
            val p = t.split("|")
            if (p.size == 4) {
                pos = p[0].toFloatOrNull() ?: pos; dur = p[1].toFloatOrNull()?.takeIf { it.isFinite() } ?: dur
                playing = p[2] == "0"; if (p[3].toIntOrNull() ?: 0 >= 2) status = ""
                if (status == "Loading…" && (p[3].toIntOrNull() ?: 0) >= 2 && p[2] == "1" && pos < 1f) w.evaluateJavascript("document.querySelector('video').play()", null)
            }
        }
    }

    fun toggle() { web?.evaluateJavascript("(function(){var v=document.querySelector('video');if(v){v.paused?v.play():v.pause()}})()", null) }
    fun seekBy(sec: Int) { web?.evaluateJavascript("(function(){var v=document.querySelector('video');if(v)v.currentTime=Math.max(0,v.currentTime+($sec))})()", null) }
    fun seekTo(sec: Float) { web?.evaluateJavascript("(function(){var v=document.querySelector('video');if(v)v.currentTime=$sec})()", null) }
    fun reload() { web?.reload(); status = "Loading…" }

    fun close() { web?.loadUrl("about:blank"); video = null; full = false; playing = false }

    /** Moves the shared WebView into [parent] (removing it from wherever it was). */
    fun attach(parent: ViewGroup, ctx: Context) {
        val w = webView(ctx)
        (w.parent as? ViewGroup)?.takeIf { it !== parent }?.removeView(w)
        if (w.parent == null) parent.addView(w, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
}

private fun mmss(s: Int): String = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)

@Composable
private fun YtSurface(modifier: Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    AndroidView(factory = { c -> android.widget.FrameLayout(c).also { YtHost.attach(it, ctx) } }, update = { YtHost.attach(it, ctx) }, modifier = modifier)
}

@Composable
private fun PollWhileLoaded() { LaunchedEffect(YtHost.video?.id) { while (YtHost.video != null) { YtHost.poll(); delay(500) } } }

/** Full-screen view: just the video with our own controls on top. */
@Composable
fun YtPlayerScreen() {
    val v = YtHost.video ?: return
    var showUi by remember { mutableStateOf(true) }
    var seeking by remember { mutableStateOf(false) }
    var seekPos by remember { mutableStateOf(0f) }
    PollWhileLoaded()
    BackHandler { YtHost.full = false }
    LaunchedEffect(showUi, YtHost.playing) { if (showUi && YtHost.playing) { delay(3500); showUi = false } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        YtSurface(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().pressClickable { showUi = !showUi })
        if (YtHost.status.isNotEmpty()) Text(YtHost.status, color = Color.White, fontSize = 13.sp, modifier = Modifier.align(Alignment.Center))
        if (showUi || !YtHost.playing) {
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0x99000000)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("▼ Minimise", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x55FFFFFF)).pressClickable { YtHost.full = false }.padding(horizontal = 14.dp, vertical = 7.dp))
                Spacer(Modifier.width(12.dp))
                Text(v.title, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("Reload", color = Color.White, fontSize = 12.sp, modifier = Modifier.pressClickable { YtHost.reload() }.padding(8.dp))
                Text("✕ Close", color = Color(0xFFFF8A80), fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.pressClickable { YtHost.close() }.padding(8.dp))
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 6.dp)) {
                if (!v.live) Slider(value = (if (seeking) seekPos else YtHost.pos).coerceIn(0f, YtHost.dur.coerceAtLeast(1f)), valueRange = 0f..YtHost.dur.coerceAtLeast(1f),
                    onValueChange = { seeking = true; seekPos = it }, onValueChangeFinished = { YtHost.seekTo(seekPos); seeking = false },
                    modifier = Modifier.height(26.dp), colors = SliderDefaults.colors(thumbColor = Blanc.violet, activeTrackColor = Blanc.violet))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    if (!v.live) Text("-10", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.pressClickable { YtHost.seekBy(-10) }.padding(8.dp))
                    Text(if (YtHost.playing) "⏸" else "▶", color = Color.White, fontSize = 26.sp, modifier = Modifier.pressClickable { YtHost.toggle() }.padding(6.dp))
                    if (!v.live) Text("+10", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.pressClickable { YtHost.seekBy(10) }.padding(8.dp))
                    Spacer(Modifier.weight(1f))
                    if (!v.live) Text(mmss(YtHost.pos.toInt()) + " / " + mmss(YtHost.dur.toInt()), color = Color.White, fontSize = 11.sp)
                }
            }
        }
    }
}

/** Small docked player: stays on screen while you move between launcher sections, so the video keeps playing. */
@Composable
fun YtMiniPlayer(modifier: Modifier, fullScreenVisible: Boolean) {
    val v = YtHost.video ?: return
    if (YtHost.full && fullScreenVisible) return
    PollWhileLoaded()
    Column(modifier.padding(12.dp).width(240.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF101218))) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            YtSurface(Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().pressClickable { YtHost.full = true })
        }
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(v.title, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (YtHost.playing) "⏸" else "▶", color = Color.White, fontSize = 18.sp, modifier = Modifier.pressClickable { YtHost.toggle() }.padding(6.dp))
            Text("⤢", color = Color.White, fontSize = 18.sp, modifier = Modifier.pressClickable { YtHost.full = true }.padding(6.dp))
            Text("✕", color = Color(0xFFFF8A80), fontSize = 16.sp, modifier = Modifier.pressClickable { YtHost.close() }.padding(6.dp))
        }
    }
}
