package net.kdt.pojavlaunch.aerix.ui.screens

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.feed.FeedApi
import net.kdt.pojavlaunch.aerix.feed.Video
import net.kdt.pojavlaunch.aerix.ui.pressClickable

private fun liveName(): String = net.kdt.pojavlaunch.aerix.bridge.PojavAccountBridge.current?.username?.takeIf { it.isNotBlank() } ?: "Player"

private val TOPICS = listOf("Live now", "Java", "Bedrock", "Tutorials", "Survival", "Redstone", "Builds", "Speedrun", "Mods")

private fun mmss(s: Int): String = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
private fun views(v: Long): String = when { v >= 1_000_000 -> "%.1fM views".format(v / 1e6); v >= 1000 -> "%.1fK views".format(v / 1e3); else -> "$v views" }

private val FEED_RED = Color(0xFFE53935)
private val FEED_BG = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF3A0D10), Color(0xFF14070A)))

@Composable
fun FeedScreen(activity: FragmentActivity, onExit: () -> Unit = {}) {
    if (net.kdt.pojavlaunch.aerix.vc.VcSession.info?.kind == "live") { VcRoomPane(onLeave = {}); return }
    val hostCtx = LocalContext.current
    if (YtHost.full && YtHost.video != null && !YtHost.music) { if (YtHost.fs) YtFullscreen(FEED_RED) else YtInlinePlayer(FEED_RED, FEED_BG, onExit); return }

    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf("Browse") }
    var query by rememberSaveable { mutableStateOf("") }
    var topic by rememberSaveable { mutableStateOf("Live now") }
    var videos by remember { mutableStateOf<List<Video>>(emptyList()) }
    var liveRooms by remember { mutableStateOf<List<net.kdt.pojavlaunch.aerix.vc.VcRoom>>(emptyList()) }
    val ctx = LocalContext.current
    var goLive by remember { mutableStateOf(false) }
    var pendingRoom by remember { mutableStateOf<net.kdt.pojavlaunch.aerix.vc.VcRoom?>(null) }
    val micPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        pendingRoom?.let { r -> scope.launch { net.kdt.pojavlaunch.aerix.vc.VcSession.join(ctx, r, liveName(), ok) } }; pendingRoom = null
    }
    fun watch(r: net.kdt.pojavlaunch.aerix.vc.VcRoom) {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) scope.launch { net.kdt.pojavlaunch.aerix.vc.VcSession.join(ctx, r, liveName(), true) } else { pendingRoom = r; micPerm.launch(android.Manifest.permission.RECORD_AUDIO) }
    }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    fun load() {
        scope.launch {
            busy = true; err = null
            runCatching {
                liveRooms = if (tab == "Browse") emptyList() else runCatching { net.kdt.pojavlaunch.aerix.vc.VcApi.list(null, "live", tab == "Blanc") }.getOrDefault(emptyList())
                    .filter { if (tab == "Blanc") it.official else !it.official }
                if (tab == "Blanc") FeedApi.official()
                else if (tab == "Community") emptyList()
                else {
                    val live = topic == "Live now" && query.isBlank()
                    val edition = if (topic == "Java") "java" else if (topic == "Bedrock") "bedrock" else null
                    val extra = when (topic) { "Tutorials" -> "tutorial how to"; "Survival", "Redstone", "Builds", "Speedrun", "Mods" -> topic.lowercase(); else -> "" }
                    FeedApi.search((query + " " + extra).trim(), live, edition)
                }
            }.onSuccess { videos = it }.onFailure { err = it.message; videos = emptyList() }
            busy = false
        }
    }
    LaunchedEffect(tab, topic) { load() }
    // Search as you type: wait for a short pause, then search once. A new keystroke cancels the old wait.
    LaunchedEffect(query) { if (tab == "Browse" && query.isNotBlank()) { kotlinx.coroutines.delay(600); load(); net.kdt.pojavlaunch.aerix.feed.SearchHistory.add(ctx, "feed", query) } }
    var recents by remember { mutableStateOf(net.kdt.pojavlaunch.aerix.feed.SearchHistory.recent(ctx, "feed")) }
    LaunchedEffect(videos) { recents = net.kdt.pojavlaunch.aerix.feed.SearchHistory.recent(ctx, "feed") }

    Column(Modifier.fillMaxSize().background(FEED_BG).padding(start = 18.dp, end = 18.dp, top = 8.dp)) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "header") { Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Feed", color = Blanc.ivory, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Go live", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFE53935)).pressClickable { goLive = true }.padding(horizontal = 14.dp, vertical = 7.dp))
            Spacer(Modifier.width(10.dp))
            IconBtn(Ico.CLOSE, 34.dp, 18.dp, Color(0x33FFFFFF)) { onExit() }
            listOf("Browse", "Blanc", "Community").forEach { t ->
                Text(t, color = if (t == tab) Color.White else Blanc.dim, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50)).background(if (t == tab) FEED_RED else Blanc.card)
                        .pressClickable { tab = t }.padding(horizontal = 16.dp, vertical = 7.dp))
            }
        }
        Text(if (tab == "Blanc") "Official Blanc videos and streams." else if (tab == "Community") "Live now from Blanc players." else "Minecraft Java and Bedrock videos and live streams, only.", color = Blanc.dim, fontSize = 12.sp)
        if (tab == "Browse") {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("Search, e.g. how to make an iron farm") },
                leadingIcon = { Icon(painterResource(R.drawable.aerix_ic_search), null, Modifier.size(18.dp)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { load() }),
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            if (query.isBlank() && recents.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent:", color = Blanc.dim, fontSize = 11.sp)
                    recents.forEach { r -> Text(r, color = Blanc.ivory, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Blanc.card).pressClickable { query = r }.padding(horizontal = 10.dp, vertical = 5.dp)) }
                    Text("Clear", color = Blanc.dim, fontSize = 11.sp, modifier = Modifier.pressClickable { net.kdt.pojavlaunch.aerix.feed.SearchHistory.clear(ctx, "feed"); recents = emptyList() }.padding(6.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TOPICS.forEach { t ->
                    Text(t, color = if (t == topic) Color.White else Blanc.dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (t == topic) FEED_RED else Blanc.card)
                            .pressClickable { if (t == topic) load() else topic = t }.padding(horizontal = 14.dp, vertical = 7.dp))
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp), color = FEED_RED)
        err?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp)) }
        if (!busy && err == null && videos.isEmpty() && liveRooms.isEmpty())
            Text(if (tab == "Blanc") "No official videos right now." else if (tab == "Community") "Nobody is live right now. Tap Go live to start." else if (topic == "Live now" && query.isBlank()) "No Minecraft streams live right now. Try another topic." else "Nothing found.",
                color = Blanc.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(8.dp))
            } }
            items(liveRooms, key = { "r" + it.id }) { r ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Blanc.card).pressClickable { watch(r) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("LIVE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFE53935)).padding(horizontal = 6.dp, vertical = 2.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.owner.ifBlank { "Blanc" } + (if (r.topic.isNotBlank()) " · " + r.topic else ""), color = Blanc.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("Watch", color = FEED_RED, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            items(videos, key = { it.id }) { v -> VideoCard(v) { YtHost.play(hostCtx, v, videos) } }
        }
    }
    if (goLive) {
        var title by remember { mutableStateOf("") }; var topic by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { goLive = false }, title = { Text("Go live") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Stream title") }, singleLine = true)
                OutlinedTextField(topic, { topic = it }, label = { Text("What are you playing?") }, singleLine = true)
                Text("After it opens, tap Camera or Share screen to start. Viewers only watch and listen.", color = Blanc.dim, fontSize = 11.sp)
            } },
            confirmButton = { TextButton(onClick = {
                if (title.isNotBlank()) { goLive = false
                    scope.launch { runCatching { net.kdt.pojavlaunch.aerix.vc.VcApi.create(ctx, title, topic, "live", liveName()) }
                        .onSuccess { watch(it) }.onFailure { android.widget.Toast.makeText(ctx, it.message ?: "Failed", android.widget.Toast.LENGTH_LONG).show() } }
                } }) { Text("Start") } },
            dismissButton = { TextButton(onClick = { goLive = false }) { Text("Cancel") } })
    }
}

@Composable
internal fun VideoCard(v: Video, onClick: () -> Unit) {
    var bmp by remember(v.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(v.id) { bmp = FeedApi.thumb(v.id) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Blanc.card).pressClickable(onClick = onClick).padding(8.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.width(168.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Blanc.cardHi)) {
            bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            if (v.live) Text("LIVE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(5.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFE53935)).padding(horizontal = 6.dp, vertical = 2.dp))
            else if (v.seconds > 0) Text(mmss(v.seconds), color = Color.White, fontSize = 10.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xCC000000)).padding(horizontal = 5.dp, vertical = 1.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, color = Blanc.ivory, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(v.channel, color = Blanc.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(if (v.views > 0) views(v.views) else null, v.published.ifBlank { null }).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, color = Blanc.dim, fontSize = 10.sp, maxLines = 1)
        }
    }
}

private class PlayerBridge(val onLog: (String) -> Unit, val onTime: (Float, Float) -> Unit, val onState: (Int) -> Unit, val onErr: (Int) -> Unit) {
    @JavascriptInterface fun err(c: Int) = onErr(c)
    @JavascriptInterface fun log(m: String) = onLog(m)
    @JavascriptInterface fun time(t: Double, d: Double) = onTime(t.toFloat(), d.toFloat())
    @JavascriptInterface fun state(s: Int) = onState(s)
}

private fun playerHtml(id: String) = """
<html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{position:absolute;inset:0;width:100%;height:100%;border:0}</style></head>
<body><div id="p"></div><script src="https://www.youtube.com/iframe_api" onerror="B.log('api script failed')"></script><script>
var pl;function onYouTubeIframeAPIReady(){B.log('api ready');pl=new YT.Player('p',{width:'100%',height:'100%',videoId:'$id',playerVars:{controls:0,playsinline:1,rel:0,modestbranding:1,iv_load_policy:3,fs:0,disablekb:1,autoplay:1,enablejsapi:1,origin:'https://www.youtube.com'},
events:{onReady:function(){setInterval(function(){try{B.time(pl.getCurrentTime(),pl.getDuration())}catch(e){}},500)},onStateChange:function(e){B.state(e.data)},onError:function(e){B.err(e.data)}}})}
window.onerror=function(m){B.log('js error: '+m)};
</script></body></html>"""

/** Fallback: YouTube's own embedded player with its own controls (no scripting needed). */
private fun basicHtml(id: String) = """
<html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{position:absolute;inset:0;width:100%;height:100%;border:0}</style></head>
<body><iframe src="https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0&origin=https://www.youtube.com" allow="autoplay; encrypted-media; picture-in-picture; fullscreen" allowfullscreen></iframe></body></html>"""

private val ALLOWED_HOSTS = listOf("youtube.com", "youtube-nocookie.com", "google.com", "gstatic.com", "ytimg.com", "googlevideo.com", "doubleclick.net", "googleapis.com", "ggpht.com")

/** Own playback UI around YouTube's official embedded player (controls hidden, driven through the IFrame API). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun FeedPlayer(v: Video, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var pos by remember { mutableStateOf(0f) }
    var dur by remember { mutableStateOf(0f) }
    var state by remember { mutableStateOf(-1) }
    var showUi by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf<String?>(null) }
    var seeking by remember { mutableStateOf(false) }
    var basic by remember { mutableStateOf(true) }
    var progress by remember { mutableStateOf(0) }
    var logLine by remember { mutableStateOf("YouTube player") }
    val web = remember {
        WebView(ctx).apply {
            settings.javaScriptEnabled = true; settings.mediaPlaybackRequiresUserGesture = false; settings.domStorageEnabled = true
            setBackgroundColor(android.graphics.Color.BLACK); setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
            settings.loadWithOverviewMode = true; settings.useWideViewPort = true; settings.javaScriptCanOpenWindowsAutomatically = false
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, p: Int) { progress = p }
                override fun onConsoleMessage(m: android.webkit.ConsoleMessage?): Boolean { if (m != null && m.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) logLine = m.message().take(80); return true }
            }
            webViewClient = object : android.webkit.WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                    val h = request?.url?.host ?: return true
                    return ALLOWED_HOSTS.none { h == it || h.endsWith("." + it) }
                }
                override fun onReceivedHttpError(view: WebView?, request: android.webkit.WebResourceRequest?, errorResponse: android.webkit.WebResourceResponse?) {
                    if (request?.isForMainFrame == true) logLine = "HTTP " + (errorResponse?.statusCode ?: 0)
                }
                override fun onReceivedError(view: WebView?, request: android.webkit.WebResourceRequest?, error: android.webkit.WebResourceError?) {
                    if (request?.isForMainFrame == true) failed = "Could not load the player (${error?.description ?: "network"})."
                }
            }
            addJavascriptInterface(PlayerBridge({ logLine = it }, { t, d -> if (!seeking) pos = t; dur = d }, { state = it },
                { c -> failed = when (c) { 2 -> "Invalid video."; 5 -> "Player error."; 100 -> "Video not found or private."; 101, 150, 153 -> "The uploader does not allow playing this video outside YouTube."; else -> "Player error ($c)." } }), "B")
            loadDataWithBaseURL("https://www.youtube.com", basicHtml(v.id), "text/html", "utf-8", null)
        }
    }
    DisposableEffect(Unit) { onDispose { web.destroy() } }
    // Watchdog: if the page has not finished loading after 10 s, say so (buttons below offer other ways to watch).
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(10_000); if (progress < 100 && failed == null) failed = "The player is slow or blocked on this network." }
    LaunchedEffect(showUi, state) { if (showUi && state == 1) { kotlinx.coroutines.delay(3500); showUi = false } }
    fun js(c: String) = web.post { web.evaluateJavascript("try{$c}catch(e){}", null) }
    val isPlaying = state == 1

    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
    val playerH = minOf(maxWidth * 9f / 16f, (maxHeight - 150.dp).coerceAtLeast(160.dp))
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            Text("← Back", color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Blanc.card).pressClickable(onClick = onClose).padding(horizontal = 14.dp, vertical = 7.dp))
            Spacer(Modifier.width(10.dp))
            if (v.live) Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFE53935)).padding(horizontal = 6.dp, vertical = 2.dp))
        }
        Box(Modifier.size(playerH * 16f / 9f, playerH).align(Alignment.CenterHorizontally).background(Color.Black)) {
            AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
            if (!basic) Box(Modifier.fillMaxSize().pressClickable { showUi = !showUi })
            if (!basic && (showUi || !isPlaying)) {
                Box(Modifier.fillMaxSize().background(Color(0x66000000)).pressClickable { showUi = !showUi }, contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        if (!v.live) Text("-10", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.pressClickable { js("pl.seekTo(Math.max(0,pl.getCurrentTime()-10),true)") }.padding(10.dp))
                        Text(if (isPlaying) "⏸" else "▶", color = Color.White, fontSize = 38.sp, modifier = Modifier.pressClickable { js(if (isPlaying) "pl.pauseVideo()" else "pl.playVideo()") }.padding(8.dp))
                        if (!v.live) Text("+10", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.pressClickable { js("pl.seekTo(pl.getCurrentTime()+10,true)") }.padding(10.dp))
                    }
                }
                if (!v.live) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp)) {
                    Slider(value = pos.coerceIn(0f, dur.coerceAtLeast(1f)), valueRange = 0f..dur.coerceAtLeast(1f),
                        onValueChange = { seeking = true; pos = it }, onValueChangeFinished = { js("pl.seekTo($pos,true)"); seeking = false },
                        modifier = Modifier.height(26.dp), colors = SliderDefaults.colors(thumbColor = FEED_RED, activeTrackColor = FEED_RED))
                    Text(mmss(pos.toInt()) + " / " + mmss(dur.toInt()), color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(v.title, color = Blanc.ivory, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(v.channel, color = Blanc.dim, fontSize = 12.sp)
        Text("Player: " + logLine + " · " + progress + "%", color = Blanc.dim, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
        failed?.let { msg -> Text(msg, color = Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Reload", color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Blanc.card).pressClickable { failed = null; progress = 0; logLine = "reloading"; web.loadDataWithBaseURL("https://www.youtube.com", basicHtml(v.id), "text/html", "utf-8", null) }.padding(horizontal = 16.dp, vertical = 8.dp))
            Text("Full YouTube page", color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Blanc.card).pressClickable { failed = null; progress = 0; logLine = "YouTube page"; web.loadUrl("https://m.youtube.com/watch?v=" + v.id) }.padding(horizontal = 16.dp, vertical = 8.dp))
            Text("Open in YouTube", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(FEED_RED).pressClickable {
                    runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/watch?v=" + v.id)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }.padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
    }
}
