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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.Dp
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
    var fs by mutableStateOf(false)
    var speed by mutableStateOf(1f); private set
    var quality by mutableStateOf("Auto"); private set

    fun applySpeed(r: Float) { speed = r; web?.evaluateJavascript("var v=document.querySelector('video');if(v)v.playbackRate=$r", null) }
    /** Best effort: YouTube decides the final quality, this asks its player for the chosen one. */
    fun applyQuality(q: String) {
        quality = q
        val k = when (q) { "144p" -> "tiny"; "240p" -> "small"; "360p" -> "medium"; "480p" -> "large"; "720p" -> "hd720"; "1080p" -> "hd1080"; else -> "auto" }
        web?.evaluateJavascript("var p=document.getElementById('movie_player');if(p){if(p.setPlaybackQualityRange){p.setPlaybackQualityRange('$k','$k');}if(p.setPlaybackQuality){p.setPlaybackQuality('$k');}}", null)
    }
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
        if (speed != 1f) w.evaluateJavascript("var v=document.querySelector('video');if(v&&v.playbackRate!=$speed)v.playbackRate=$speed", null)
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

    fun close() { web?.loadUrl("about:blank"); video = null; full = false; fs = false; playing = false }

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



private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private val QUALITIES = listOf("Auto", "144p", "240p", "360p", "480p", "720p", "1080p")

@Composable
internal fun IconBtn(k: Ico, size: Dp = 40.dp, icon: Dp = 22.dp, bg: Color = Color(0x66000000), tint: Color = Color.White, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(bg).pressClickable(onClick = onClick), contentAlignment = Alignment.Center) { Ic(k, icon, tint) }
}

@Composable
private fun OptChip(text: String, on: Boolean, accent: Color, onClick: () -> Unit) {
    Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) accent else Color(0x33FFFFFF)).pressClickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp))
}

@Composable
private fun SettingsPanel(accent: Color, onDismiss: () -> Unit, modifier: Modifier) {
    Column(modifier.width(320.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xF2141418)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Playback", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Box(Modifier.pressClickable(onClick = onDismiss).padding(4.dp)) { Ic(Ico.CLOSE, 18.dp) }
        }
        Text("Speed", color = Color(0xFFBBBBC4), fontSize = 11.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SPEEDS.forEach { r -> OptChip(if (r == 1f) "Normal" else "${r}x", YtHost.speed == r, accent) { YtHost.applySpeed(r) } }
        }
        Text("Quality", color = Color(0xFFBBBBC4), fontSize = 11.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QUALITIES.forEach { q -> OptChip(q, YtHost.quality == q, accent) { YtHost.applyQuality(q) } }
        }
    }
}

@Composable
private fun SeekBar(accent: Color, live: Boolean) {
    var seeking by remember { mutableStateOf(false) }
    var seekPos by remember { mutableStateOf(0f) }
    if (live) return
    Slider(value = (if (seeking) seekPos else YtHost.pos).coerceIn(0f, YtHost.dur.coerceAtLeast(1f)), valueRange = 0f..YtHost.dur.coerceAtLeast(1f),
        onValueChange = { seeking = true; seekPos = it }, onValueChangeFinished = { YtHost.seekTo(seekPos); seeking = false },
        modifier = Modifier.fillMaxWidth().height(24.dp), colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = accent))
}

/** True full screen: only the video, filling the whole phone screen, with our own controls. */
@Composable
fun YtFullscreen(accent: Color) {
    val v = YtHost.video ?: return
    var showUi by remember { mutableStateOf(true) }
    var settings by remember { mutableStateOf(false) }
    PollWhileLoaded()
    BackHandler { YtHost.fs = false }
    LaunchedEffect(showUi, YtHost.playing, settings) { if (showUi && YtHost.playing && !settings) { delay(3500); showUi = false } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        YtSurface(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().pressClickable { showUi = !showUi; settings = false })
        if (YtHost.status.isNotEmpty()) Text(YtHost.status, color = Color.White, fontSize = 13.sp, modifier = Modifier.align(Alignment.Center))
        if (showUi || !YtHost.playing) {
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0x88000000)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Ico.BACK) { YtHost.fs = false }
                Spacer(Modifier.width(12.dp))
                Text(v.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconBtn(Ico.TUNE) { settings = !settings }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x88000000)).padding(horizontal = 16.dp, vertical = 8.dp)) {
                SeekBar(accent, v.live)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(if (YtHost.playing) Ico.PAUSE else Ico.PLAY, 44.dp, 24.dp, accent) { YtHost.toggle() }
                    Spacer(Modifier.width(12.dp))
                    if (!v.live) Text(mmss(YtHost.pos.toInt()) + " / " + mmss(YtHost.dur.toInt()), color = Color.White, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    IconBtn(Ico.FULL_EXIT) { YtHost.fs = false }
                }
            }
        }
        if (settings) SettingsPanel(accent, { settings = false }, Modifier.align(Alignment.TopEnd).padding(top = 68.dp, end = 14.dp))
    }
}

/** Normal (small) player page: video on the left with our own controls, up-next list on the right. */
@Composable
fun YtInlinePlayer(accent: Color, bg: androidx.compose.ui.graphics.Brush, onExit: () -> Unit) {
    val v = YtHost.video ?: return
    var settings by remember { mutableStateOf(false) }
    val mctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    PollWhileLoaded()
    BackHandler { YtHost.full = false }
    Box(Modifier.fillMaxSize().background(bg)) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Ico.DOWN, 38.dp, 20.dp, Color(0x33FFFFFF)) { YtHost.full = false }
                Spacer(Modifier.width(10.dp))
                Text("Now watching", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                IconBtn(Ico.CLOSE, 38.dp, 20.dp, Color(0x33FFFFFF)) { onExit() }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1.15f)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
                        YtSurface(Modifier.fillMaxSize())
                        if (YtHost.status.isNotEmpty()) Text(YtHost.status, color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center))
                        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 2.dp)) {
                            SeekBar(accent, v.live)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconBtn(if (YtHost.playing) Ico.PAUSE else Ico.PLAY, 34.dp, 18.dp, accent) { YtHost.toggle() }
                                Spacer(Modifier.width(8.dp))
                                if (!v.live) Text(mmss(YtHost.pos.toInt()) + " / " + mmss(YtHost.dur.toInt()), color = Color.White, fontSize = 11.sp)
                                Spacer(Modifier.weight(1f))
                                IconBtn(Ico.TUNE, 34.dp, 18.dp, Color.Transparent) { settings = !settings }
                                IconBtn(Ico.FULL, 34.dp, 18.dp, Color.Transparent) { YtHost.fs = true }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(v.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(v.channel, color = Color(0xFFFF8A80), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(Color(0x22FFFFFF)).padding(10.dp)) {
                    Text("Up next", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(YtHost.queue, key = { it.id }) { q ->
                            val cur = q.id == v.id
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (cur) Color(0x55E53935) else Color(0x22000000))
                                .pressClickable { if (!cur) YtHost.play(mctx, q, YtHost.queue, YtHost.music) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                YtCover(q.id, 64, 36, 6)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(q.title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(q.channel, color = Color(0xFFCCCCDD), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (settings) SettingsPanel(accent, { settings = false }, Modifier.align(Alignment.CenterStart).padding(start = 24.dp))
    }
}

/** Music "Now Playing" layout: video panel + controls on the left, queue on the right. The video stays visible. */
@Composable
fun YtMusicScreen(onExit: () -> Unit) {
    val v = YtHost.video ?: return
    val pink = Color(0xFFFF5C7A)
    val mctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    PollWhileLoaded()
    BackHandler { YtHost.full = false }
    val bg = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF3A1236), Color(0xFF16091F)))
    Row(Modifier.fillMaxSize().background(bg).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(Color(0x33FFFFFF)).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Ico.DOWN, 36.dp, 20.dp, Color(0x33FFFFFF)) { YtHost.full = false }
                Spacer(Modifier.width(10.dp))
                Text("Now Playing", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                IconBtn(Ico.CLOSE, 36.dp, 20.dp, Color(0x33FFFFFF)) { onExit() }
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
                SeekBar(pink, false)
                Row(Modifier.fillMaxWidth()) {
                    Text(mmss(YtHost.pos.toInt()), color = Color(0xFFCCCCDD), fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text(mmss(YtHost.dur.toInt()), color = Color(0xFFCCCCDD), fontSize = 11.sp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(Ico.PREV, 44.dp, 24.dp, Color.Transparent) { YtHost.prev() }
                    IconBtn(if (YtHost.playing) Ico.PAUSE else Ico.PLAY, 52.dp, 26.dp, pink) { YtHost.toggle() }
                    IconBtn(Ico.NEXT, 44.dp, 24.dp, Color.Transparent) { YtHost.next() }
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

/** Small docked player: stays on screen while you move between launcher sections, so the video keeps playing. */
@Composable
fun YtMiniPlayer(modifier: Modifier, fullScreenVisible: Boolean, onExpand: () -> Unit) {
    val v = YtHost.video ?: return
    if (YtHost.full && fullScreenVisible) return
    PollWhileLoaded()
    Column(modifier.padding(12.dp).width(240.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF101218))) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            YtSurface(Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().pressClickable { onExpand() })
        }
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(v.title, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconBtn(if (YtHost.playing) Ico.PAUSE else Ico.PLAY, 30.dp, 16.dp, Color.Transparent) { YtHost.toggle() }
            IconBtn(Ico.FULL, 30.dp, 16.dp, Color.Transparent) { onExpand() }
            IconBtn(Ico.CLOSE, 30.dp, 16.dp, Color.Transparent, Color(0xFFFF8A80)) { YtHost.close() }
        }
    }
}
