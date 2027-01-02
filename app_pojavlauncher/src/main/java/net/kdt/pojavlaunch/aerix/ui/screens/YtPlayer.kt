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
import androidx.compose.foundation.lazy.items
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
    var queue by mutableStateOf<List<Video>>(emptyList()); private set
    var music by mutableStateOf(false); private set
    private var advancing = false
    private var web: WebView? = null
    private var wrapper: MutableContextWrapper? = null

    // Hides everything on the YouTube page except the video and stretches the video over the whole view.
    private const val CLEAN = """(function(){var v=document.querySelector('video');if(!v)return 'none';
if(!window.__blanc){window.__blanc=1;var s=document.createElement('style');
s.textContent='html,body{overflow:hidden!important;background:#000!important}html *{visibility:hidden!important}video{visibility:visible!important;position:fixed!important;top:0!important;left:0!important;width:100vw!important;height:100vh!important;z-index:2147483646!important;object-fit:contain!important;background:#000!important}';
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

    fun play(ctx: Context, v: Video, list: List<Video> = emptyList(), asMusic: Boolean = false) {
        webView(ctx)
        queue = if (list.isEmpty()) listOf(v) else list; music = asMusic
        load(v, true)
    }

    private fun load(v: Video, showFull: Boolean) {
        val w = web ?: return
        advancing = false
        video = v; if (showFull) full = true; playing = false; pos = 0f; dur = 0f; status = "Loading…"
        w.loadUrl("https://m.youtube.com/watch?v=" + v.id)
    }

    fun next() { val i = queue.indexOfFirst { it.id == video?.id }; if (i >= 0 && i + 1 < queue.size) load(queue[i + 1], false) }
    fun prev() { val i = queue.indexOfFirst { it.id == video?.id }; if (pos > 5f || i <= 0) seekTo(0f) else load(queue[i - 1], false) }

    /** Called about twice a second while something is loaded: keeps the page clean and reads the video state. */
    fun poll() {
        val w = web ?: return
        w.evaluateJavascript(CLEAN) { r ->
            val t = r?.trim('"') ?: return@evaluateJavascript
            val p = t.split("|")
            if (p.size == 4) {
                pos = p[0].toFloatOrNull() ?: pos; dur = p[1].toFloatOrNull()?.takeIf { it.isFinite() } ?: dur
                if (music && !advancing && dur > 5f && pos >= dur - 0.8f && p[2] == "1") { advancing = true; next() }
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
        w.onResume(); w.resumeTimers()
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

/** Music "Now Playing" layout: video panel + controls on the left, queue on the right. The video stays visible. */
@Composable
fun YtMusicScreen() {
    val v = YtHost.video ?: return
    var seeking by remember { mutableStateOf(false) }
    var seekPos by remember { mutableStateOf(0f) }
    PollWhileLoaded()
    BackHandler { YtHost.full = false }
    val mctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val bg = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF2B1630), Color(0xFF120E22)))
    Row(Modifier.fillMaxSize().background(bg).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(Color(0x33FFFFFF)).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⌄", color = Color.White, fontSize = 24.sp, modifier = Modifier.pressClickable { YtHost.full = false }.padding(end = 10.dp))
                Text("Now Playing", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("✕", color = Color(0xFFFF8A80), fontSize = 16.sp, modifier = Modifier.pressClickable { YtHost.close() }.padding(6.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(190.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(Color.Black)) {
                    YtSurface(Modifier.fillMaxSize())
                    if (YtHost.status.isNotEmpty()) Text(YtHost.status, color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.Center))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(v.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(v.channel, color = Color(0xFFFF6B8A), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0x22000000)).padding(horizontal = 12.dp, vertical = 4.dp)) {
                Slider(value = (if (seeking) seekPos else YtHost.pos).coerceIn(0f, YtHost.dur.coerceAtLeast(1f)), valueRange = 0f..YtHost.dur.coerceAtLeast(1f),
                    onValueChange = { seeking = true; seekPos = it }, onValueChangeFinished = { YtHost.seekTo(seekPos); seeking = false },
                    modifier = Modifier.height(22.dp), colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFFFF5C7A)))
                Row(Modifier.fillMaxWidth()) {
                    Text(mmss(YtHost.pos.toInt()), color = Color(0xFFCCCCDD), fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text(mmss(YtHost.dur.toInt()), color = Color(0xFFCCCCDD), fontSize = 11.sp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    Text("⏮", color = Color.White, fontSize = 24.sp, modifier = Modifier.pressClickable { YtHost.prev() }.padding(8.dp))
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFF5C7A)).pressClickable { YtHost.toggle() }, contentAlignment = Alignment.Center) {
                        Text(if (YtHost.playing) "⏸" else "▶", color = Color.White, fontSize = 20.sp)
                    }
                    Text("⏭", color = Color.White, fontSize = 24.sp, modifier = Modifier.pressClickable { YtHost.next() }.padding(8.dp))
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(Color(0x33FFFFFF)).padding(14.dp)) {
            Text("Queue (${YtHost.queue.size})", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(YtHost.queue, key = { it.id }) { q ->
                    val cur = q.id == v.id
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (cur) Color(0x55FF5C7A) else Color(0x22000000))
                        .pressClickable { if (!cur) YtHost.play(mctx, q, YtHost.queue, true) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        YtCover(q.id, 44, 44, 8)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(q.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(q.channel, color = Color(0xFFCCCCDD), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
