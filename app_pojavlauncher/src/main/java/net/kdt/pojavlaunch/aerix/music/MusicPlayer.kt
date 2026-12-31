package net.kdt.pojavlaunch.aerix.music

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class Track(val id: String, val title: String, val artist: String, val art: String?, val seconds: Int, val plays: Long)

/**
 * Free music from Audius (open API, full-length tracks, no key). Playback lives in the launcher process behind a
 * foreground service, so it keeps going while Minecraft runs; the game menu and the notification control it.
 */
object MusicPlayer {
    private const val APP = "BlancLauncher"
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var host: String? = null
    private var mp: MediaPlayer? = null
    private lateinit var app: Context

    val queue = mutableStateListOf<Track>()
    var index by mutableStateOf(-1); private set
    var playing by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    var position by mutableStateOf(0); private set
    var duration by mutableStateOf(0); private set
    var error by mutableStateOf<String?>(null); private set
    var volume by mutableStateOf(0.8f); private set
    var shuffle by mutableStateOf(false)
    val current: Track? get() = queue.getOrNull(index)

    private val art = object : LruCache<String, Bitmap>(24 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount / 1024 }

    fun init(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
        volume = app.getSharedPreferences("blanc_music", Context.MODE_PRIVATE).getFloat("vol", 0.8f)
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).header("User-Agent", "BlancLauncher").build()).execute().use {
            if (!it.isSuccessful) error("HTTP ${it.code}")
            it.body!!.string()
        }
    }

    private suspend fun apiHost(): String {
        host?.let { return it }
        val h = runCatching {
            val arr = JSONObject(get("https://api.audius.co")).getJSONArray("data")
            arr.getString((0 until arr.length()).random())
        }.getOrDefault("https://api.audius.co")
        host = h; return h
    }

    private fun parse(json: String): List<Track> {
        val arr = JSONObject(json).optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            if (o.optBoolean("is_streamable", true).not()) return@mapNotNull null
            val a = o.optJSONObject("artwork")
            Track(o.getString("id"), o.optString("title"), o.optJSONObject("user")?.optString("name").orEmpty(),
                a?.optString("480x480")?.ifBlank { null } ?: a?.optString("150x150")?.ifBlank { null },
                o.optInt("duration"), o.optLong("play_count"))
        }
    }

    private suspend fun api(path: String): List<Track> {
        repeat(3) {
            try { return parse(get(apiHost() + path)) } catch (e: Exception) { host = null }
        }
        throw java.io.IOException("Music service unreachable. Check your internet.")
    }

    suspend fun search(q: String): List<Track> = api("/v1/tracks/search?query=${java.net.URLEncoder.encode(q, "UTF-8")}&limit=40&app_name=$APP")
    suspend fun trending(genre: String? = null, time: String = "week"): List<Track> =
        api("/v1/tracks/trending?limit=30&time=$time&app_name=$APP" + (genre?.let { "&genre=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""))

    suspend fun cover(url: String?): Bitmap? {
        if (url == null) return null
        art.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    r.body?.bytes()?.let { b ->
                        val o = BitmapFactory.Options().apply { inSampleSize = 2 }
                        BitmapFactory.decodeByteArray(b, 0, b.size, o)
                    }
                }
            }.getOrNull()?.also { art.put(url, it) }
        }
    }

    /** Songs stored on the phone (MediaStore). Needs the audio read permission. */
    suspend fun localTracks(): List<Track> = withContext(Dispatchers.IO) {
        val out = ArrayList<Track>()
        val col = android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val proj = arrayOf(android.provider.MediaStore.Audio.Media._ID, android.provider.MediaStore.Audio.Media.TITLE, android.provider.MediaStore.Audio.Media.ARTIST, android.provider.MediaStore.Audio.Media.DURATION)
        runCatching {
            app.contentResolver.query(col, proj, android.provider.MediaStore.Audio.Media.IS_MUSIC + " != 0", null, android.provider.MediaStore.Audio.Media.DATE_ADDED + " DESC")?.use { c ->
                while (c.moveToNext() && out.size < 1000) {
                    val uri = android.content.ContentUris.withAppendedId(col, c.getLong(0))
                    out.add(Track("local:$uri", c.getString(1) ?: "Unknown", c.getString(2)?.takeIf { it != "<unknown>" } ?: "On this phone", null, c.getInt(3) / 1000, 0))
                }
            }
        }
        out
    }

    /** Replaces the queue with [tracks] and starts at [start]. */
    fun playList(tracks: List<Track>, start: Int) {
        queue.clear(); queue.addAll(tracks); playAt(start)
    }

    /** Follows Audius' redirect ourselves so MediaPlayer gets the final CDN link (it handles redirects badly). */
    private suspend fun resolveStream(id: String): String = withContext(Dispatchers.IO) {
        val url = apiHost() + "/v1/tracks/$id/stream?app_name=$APP"
        http.newCall(Request.Builder().url(url).header("Range", "bytes=0-1").header("User-Agent", "BlancLauncher").build()).execute().use { r ->
            if (!r.isSuccessful && r.code != 206) error("stream HTTP ${r.code}")
            r.request.url.toString()
        }
    }

    private var gen = 0

    fun playAt(i: Int) {
        val t = queue.getOrNull(i) ?: return
        index = i; error = null; loading = true; position = 0; duration = t.seconds * 1000
        runCatching { startService() }
        release()
        val my = ++gen
        scope.launch {
            var failure = "Could not play this track"
            for (attempt in 0..2) {
                try {
                    val local = t.id.startsWith("local:")
                    val url = if (local) t.id.removePrefix("local:") else resolveStream(t.id)
                    if (gen != my) return@launch
                    val done = kotlinx.coroutines.CompletableDeferred<Boolean>()
                    val p = MediaPlayer()
                    p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    p.setVolume(volume, volume)
                    p.setOnPreparedListener { it.start(); loading = false; playing = true; duration = it.duration; refreshNotification(); done.complete(true) }
                    p.setOnCompletionListener { next() }
                    p.setOnErrorListener { _, what, extra -> failure = "Playback error ($what/$extra)"; if (!done.isCompleted) done.complete(false) else { playing = false; error = failure; refreshNotification() }; true }
                    if (gen != my) { p.release(); return@launch }
                    mp = p
                    withContext(Dispatchers.IO) { if (local) p.setDataSource(app, android.net.Uri.parse(url)) else p.setDataSource(url) }
                    p.prepareAsync()
                    if (kotlinx.coroutines.withTimeoutOrNull(20_000) { done.await() } == true) { tick(p); return@launch }
                    runCatching { p.release() }; if (mp === p) mp = null
                } catch (e: Exception) { failure = e.message ?: failure }
                host = null   // try another Audius node
                if (gen != my) return@launch   // user picked another song meanwhile
            }
            loading = false; playing = false; error = failure; refreshNotification()
        }
    }

    private fun tick(p: MediaPlayer) = scope.launch {
        while (mp === p) {
            runCatching { if (p.isPlaying) position = p.currentPosition }
            delay(500)
        }
    }

    private fun release() { runCatching { mp?.release() }; mp = null; playing = false }

    fun toggle() {
        val p = mp ?: run { if (current != null) playAt(index); return }
        runCatching { if (p.isPlaying) { p.pause(); playing = false } else { p.start(); playing = true } }
        refreshNotification()
    }

    fun next() {
        if (queue.isEmpty()) return
        playAt(if (shuffle && queue.size > 1) (queue.indices - index).random() else (index + 1) % queue.size)
    }

    fun prev() {
        if (queue.isEmpty()) return
        if (position > 4000) { runCatching { mp?.seekTo(0) }; return }
        playAt((index - 1 + queue.size) % queue.size)
    }

    fun seek(ms: Int) { runCatching { mp?.seekTo(ms); position = ms } }

    fun setVolumeLevel(v: Float) {
        volume = v.coerceIn(0f, 1f)
        runCatching { mp?.setVolume(volume, volume) }
        if (::app.isInitialized) app.getSharedPreferences("blanc_music", Context.MODE_PRIVATE).edit().putFloat("vol", volume).apply()
    }

    fun stop() { gen++; release(); index = -1; queue.clear(); loading = false; stopService() }

    private fun startService() {
        if (!::app.isInitialized) return
        val i = Intent(app, MusicService::class.java)
        if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i) else app.startService(i)
    }
    private fun stopService() { if (::app.isInitialized) app.stopService(Intent(app, MusicService::class.java)) }
    private fun refreshNotification() { MusicService.refresh() }
}
