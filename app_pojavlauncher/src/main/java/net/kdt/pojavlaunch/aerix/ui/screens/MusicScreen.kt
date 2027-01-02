package net.kdt.pojavlaunch.aerix.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import net.kdt.pojavlaunch.aerix.ui.pressClickable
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
import androidx.fragment.app.FragmentActivity
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.music.MusicPlayer
import net.kdt.pojavlaunch.aerix.music.Track

private val GENRES = listOf("Trending", "My music", "Phonk", "Funk", "Gaming", "Remix", "Bollywood", "Punjabi", "Electronic", "Hip-Hop/Rap", "Pop", "Rock", "Lo-Fi", "Ambient", "Dance", "Indie")
/** Chips that run a normal search instead of Audius' fixed genre lists. */
private val YT_SHELVES = listOf("Top songs" to "top songs 2026", "Bollywood hits" to "bollywood hit songs", "Punjabi" to "punjabi songs", "Phonk" to "phonk music", "Minecraft music" to "minecraft songs music", "Lo-fi beats" to "lofi hip hop beats")
private val SOURCES = listOf("YouTube", "Audius")
private val SEARCH_CHIPS = setOf("Phonk", "Funk", "Gaming", "Remix", "Bollywood", "Punjabi")

private fun mmss(ms: Int): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

private val PINK = Color(0xFFFF5C7A)
private val MUSIC_BG = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF3A1236), Color(0xFF16091F)))

@Composable
private fun Cover(url: String?, size: Int, radius: Int = 10) {
    var bmp by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(url) { bmp = MusicPlayer.cover(url) }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(radius.dp)).background(Blanc.cardHi), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text("♪", color = Blanc.dim, fontSize = (size / 3).sp)
    }
}

@Composable
private fun TrackCard(t: Track, onClick: () -> Unit) {
    Column(Modifier.width(132.dp).pressClickable(onClick = onClick)) {
        Cover(t.art, 132, 12)
        Spacer(Modifier.height(6.dp))
        Text(t.title, color = Blanc.ivory, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(t.artist, color = Blanc.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SrcChip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(text, color = if (on) Color.White else Blanc.dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) PINK else Blanc.card).pressClickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp))
}

@Composable
fun MusicScreen(activity: FragmentActivity, onExit: () -> Unit = {}) {
    val hostCtx = LocalContext.current
    if (YtHost.full && YtHost.video != null && YtHost.music) { YtMusicScreen(onExit); return }
    var source by rememberSaveable { mutableStateOf("YouTube") }
    var ytShelves by remember { mutableStateOf<Map<String, List<net.kdt.pojavlaunch.aerix.feed.Video>>>(emptyMap()) }
    var ytResults by remember { mutableStateOf<List<net.kdt.pojavlaunch.aerix.feed.Video>>(emptyList()) }
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { MusicPlayer.init(ctx) }
    var query by rememberSaveable { mutableStateOf("") }
    var genre by rememberSaveable { mutableStateOf("Trending") }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var shelf by remember { mutableStateOf<Map<String, List<Track>>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableStateOf("") }

    var permTick by remember { mutableStateOf(0) }
    var local by remember { mutableStateOf<List<Track>>(emptyList()) }
    var localLoaded by remember { mutableStateOf(false) }
    val audioPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) permTick++ else err = "Allow audio access to see songs on your phone."
    }
    LaunchedEffect(genre, permTick) {
        if (genre == "My music") {
            val perm = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE
            if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, perm) != android.content.pm.PackageManager.PERMISSION_GRANTED) { audioPerm.launch(perm); return@LaunchedEffect }
            busy = true; local = MusicPlayer.localTracks(); localLoaded = true; busy = false
            return@LaunchedEffect
        }
        if (shelf.containsKey(genre)) return@LaunchedEffect
        busy = true; err = null
        runCatching { MusicPlayer.trending(if (genre == "Trending") null else genre) }
            .onSuccess { shelf = shelf + (genre to it) }.onFailure { err = it.message }
        busy = false
    }
    LaunchedEffect(Unit) {
        // Extra horizontal rows so the page feels full: a few genres load in the background.
        for (g in listOf("Electronic", "Lo-Fi", "Pop")) {
            if (!shelf.containsKey(g)) runCatching { MusicPlayer.trending(g) }.onSuccess { shelf = shelf + (g to it) }
        }
    }
    suspend fun doSearch() {
        if (source == "YouTube") {
            if (query.isBlank()) return
            busy = true; err = null
            runCatching { net.kdt.pojavlaunch.aerix.feed.FeedApi.music(query) }.onSuccess { ytResults = it; searched = query.trim() }.onFailure { err = it.message }
            busy = false; return
        }
        if (query.isBlank()) { results = emptyList(); searched = ""; return }
        busy = true; err = null
        runCatching { MusicPlayer.search(query.trim()) }.onSuccess { results = it; searched = query.trim() }.onFailure { err = it.message }
        busy = false
    }
    val scope = rememberCoroutineScope()
    // Search as you type (after a short pause) and remember recent searches.
    LaunchedEffect(source) {
        if (source == "YouTube" && ytShelves.isEmpty()) {
            busy = true
            for ((title, q) in YT_SHELVES) runCatching { net.kdt.pojavlaunch.aerix.feed.FeedApi.music(q) }
                .onSuccess { ytShelves = ytShelves + (title to it.take(15)) }.onFailure { err = it.message }
            busy = false
        }
    }
    LaunchedEffect(query) { if (query.isBlank()) { searched = ""; results = emptyList() } else { kotlinx.coroutines.delay(500); doSearch(); net.kdt.pojavlaunch.aerix.feed.SearchHistory.add(ctx, "music", query) } }
    var recents by remember { mutableStateOf(net.kdt.pojavlaunch.aerix.feed.SearchHistory.recent(ctx, "music")) }
    LaunchedEffect(searched) { recents = net.kdt.pojavlaunch.aerix.feed.SearchHistory.recent(ctx, "music") }

    Column(Modifier.fillMaxSize().background(MUSIC_BG).padding(start = 18.dp, end = 18.dp, top = 8.dp)) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
            item(key = "header") { Column {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF3A1B33), Color(0xFF1C1233)))).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("YOUR MUSIC", color = Color(0xFFFF6B8A), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconBtn(Ico.CLOSE, 34.dp, 18.dp, Color(0x33FFFFFF)) { onExit() }
            }
            Text("Listen your way", color = Blanc.ivory, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Songs for every moment, in the launcher and in the game.", color = Blanc.dim, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SOURCES.forEach { src -> SrcChip(src, source == src) { source = src; query = ""; searched = ""; results = emptyList(); ytResults = emptyList() } }
        }
        if (source == "YouTube") Text("YouTube songs play inside the launcher only (YouTube's rules). For music while Minecraft runs, use Audius or My music.", color = Blanc.dim, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text("Search songs, artists") },
            leadingIcon = { Icon(painterResource(R.drawable.aerix_ic_search), null, Modifier.size(18.dp)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { scope.launch { doSearch() } }),
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
        )
        if (query.isBlank() && recents.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent:", color = Blanc.dim, fontSize = 11.sp)
                recents.forEach { r -> Text(r, color = Blanc.ivory, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Blanc.card).pressClickable { query = r }.padding(horizontal = 10.dp, vertical = 5.dp)) }
                Text("Clear", color = Blanc.dim, fontSize = 11.sp, modifier = Modifier.pressClickable { net.kdt.pojavlaunch.aerix.feed.SearchHistory.clear(ctx, "music"); recents = emptyList() }.padding(6.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (source == "Audius") Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GENRES.forEach { g ->
                val on = g == genre && searched.isEmpty()
                Text(g, color = if (on) Color.White else Blanc.dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) PINK else Blanc.card)
                        .pressClickable { if (g in SEARCH_CHIPS) { query = g } else { query = ""; searched = ""; results = emptyList(); genre = g } }.padding(horizontal = 14.dp, vertical = 7.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = PINK)
        err?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp)) }

            } }
            if (source == "YouTube") {
                if (query.isBlank()) {
                    ytShelves.forEach { (title, list) ->
                        item(key = "yt$title") {
                            Text(title, color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Spacer(Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(list, key = { it.id }) { v -> SongCard(v) { YtHost.play(hostCtx, v, list, true) } } }
                        }
                    }
                } else {
                    if (!busy && err == null && ytResults.isEmpty()) item { Text("No songs found.", color = Blanc.dim, fontSize = 12.sp) }
                    items(ytResults, key = { it.id }) { v -> YtSongRow(v) { YtHost.play(hostCtx, v, ytResults, true) } }
                }
            } else if (searched.isNotEmpty()) {
                item { Text("Results for \"$searched\"", color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                item {
                    if (results.isEmpty() && !busy) Text("Nothing found.", color = Blanc.dim, fontSize = 12.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(results) { i, t -> TrackCard(t) { MusicPlayer.playList(results, i) } }
                    }
                }
                items(results.take(15)) { t -> TrackRow(t) { MusicPlayer.playList(results, results.indexOf(t)) } }
            } else if (genre == "My music") {
                item { Text("On this phone", color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                if (localLoaded && local.isEmpty()) item { Text("No songs found on this phone.", color = Blanc.dim, fontSize = 12.sp) }
                items(local, key = { it.id }) { t -> TrackRow(t) { MusicPlayer.playList(local, local.indexOf(t)) } }
            } else {
                shelf.entries.sortedBy { if (it.key == genre) 0 else 1 }.forEach { (name, list) ->
                    item(key = name) {
                        Text(if (name == "Trending") "Trending this week" else name, color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(list) { i, t -> TrackCard(t) { MusicPlayer.playList(list, i) } }
                        }
                    }
                }
            }
        }
        NowPlayingBar()
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TrackRow(t: Track, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Blanc.card).pressClickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Cover(t.art, 44, 8)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, color = Blanc.ivory, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, color = Blanc.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(mmss(t.seconds * 1000), color = Blanc.dim, fontSize = 11.sp)
    }
}

@Composable
private fun NowPlayingBar() {
    val t = MusicPlayer.current ?: return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Blanc.cardHi).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(t.art, 46, 10)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, color = Blanc.ivory, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(MusicPlayer.error ?: if (MusicPlayer.loading) "Loading…" else t.artist,
                    color = if (MusicPlayer.error != null) Color(0xFFFF8A80) else Blanc.dim, fontSize = 11.sp, maxLines = 1)
            }
            Text("⏮", color = Blanc.ivory, fontSize = 20.sp, modifier = Modifier.pressClickable { MusicPlayer.prev() }.padding(8.dp))
            Box(Modifier.pressClickable { MusicPlayer.toggle() }.padding(8.dp)) { Ic(if (MusicPlayer.playing) Ico.PAUSE else Ico.PLAY, 24.dp, PINK) }
            Text("⏭", color = Blanc.ivory, fontSize = 20.sp, modifier = Modifier.pressClickable { MusicPlayer.next() }.padding(8.dp))
            Text("✕", color = Blanc.dim, fontSize = 16.sp, modifier = Modifier.pressClickable { MusicPlayer.stop() }.padding(8.dp))
        }
        val dur = MusicPlayer.duration.coerceAtLeast(1)
        Slider(value = MusicPlayer.position.toFloat().coerceIn(0f, dur.toFloat()), onValueChange = { MusicPlayer.seek(it.toInt()) },
            valueRange = 0f..dur.toFloat(), modifier = Modifier.height(24.dp),
            colors = SliderDefaults.colors(thumbColor = PINK, activeTrackColor = PINK))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(mmss(MusicPlayer.position) + " / " + mmss(MusicPlayer.duration), color = Blanc.dim, fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            Text("Vol", color = Blanc.dim, fontSize = 10.sp)
            Slider(value = MusicPlayer.volume, onValueChange = { MusicPlayer.setVolumeLevel(it) }, modifier = Modifier.width(110.dp).height(24.dp),
                colors = SliderDefaults.colors(thumbColor = Blanc.ivory, activeTrackColor = Blanc.ivory))
            Text(if (MusicPlayer.shuffle) "Shuffle on" else "Shuffle", color = if (MusicPlayer.shuffle) PINK else Blanc.dim, fontSize = 10.sp,
                modifier = Modifier.pressClickable { MusicPlayer.shuffle = !MusicPlayer.shuffle }.padding(start = 8.dp))
        }
    }
}

@Composable
internal fun YtCover(id: String, w: Int, h: Int, radius: Int = 10) {
    var bmp by remember(id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(id) { bmp = net.kdt.pojavlaunch.aerix.feed.FeedApi.thumb(id) }
    Box(Modifier.size(w.dp, h.dp).clip(RoundedCornerShape(radius.dp)).background(Blanc.cardHi), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Text("♪", color = Blanc.dim, fontSize = 20.sp)
    }
}

@Composable
private fun SongCard(v: net.kdt.pojavlaunch.aerix.feed.Video, onClick: () -> Unit) {
    Column(Modifier.width(150.dp).pressClickable(onClick = onClick)) {
        YtCover(v.id, 150, 150, 12)
        Spacer(Modifier.height(6.dp))
        Text(v.title, color = Blanc.ivory, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(v.channel, color = Blanc.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun YtSongRow(v: net.kdt.pojavlaunch.aerix.feed.Video, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Blanc.card).pressClickable(onClick = onClick).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        YtCover(v.id, 56, 56, 8)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, color = Blanc.ivory, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(v.channel, color = Blanc.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (v.seconds > 0) Text(mmss(v.seconds * 1000), color = Blanc.dim, fontSize = 11.sp)
    }
}
