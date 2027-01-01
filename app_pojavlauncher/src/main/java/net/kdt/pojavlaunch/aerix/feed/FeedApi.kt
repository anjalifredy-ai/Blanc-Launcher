package net.kdt.pojavlaunch.aerix.feed

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class Video(val id: String, val title: String, val channel: String, val seconds: Int, val views: Long, val live: Boolean, val published: String)

/** Minecraft-only video search through public Invidious instances (no API key). Playback itself uses YouTube's official embedded player. */
object FeedApi {
    private val http = OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
    private val fallback = listOf("https://inv.nadeko.net", "https://yewtu.be", "https://invidious.nerdvpn.de", "https://invidious.privacyredirect.com", "https://invidious.f5.si", "https://iv.melmac.space")
    private var hosts: List<String>? = null
    /** Instances are queried in parallel and the first useful answer wins; slow ones never block the result. */
    private val raceScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val thumbs = object : LruCache<String, Bitmap>(24 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount / 1024 }

    private fun get(url: String): String = http.newCall(Request.Builder().url(url).header("User-Agent", "BlancLauncher").build()).execute().use {
        if (!it.isSuccessful) error("HTTP ${it.code}")
        it.body!!.string()
    }

    private fun instances(): List<String> {
        hosts?.let { return it }
        val found = runCatching {
            val arr = JSONArray(get("https://api.invidious.io/instances.json?sort_type=health"))
            (0 until arr.length()).mapNotNull { i ->
                val e = arr.optJSONArray(i) ?: return@mapNotNull null
                val m = e.optJSONObject(1) ?: return@mapNotNull null
                if (m.optBoolean("api") && m.optString("type") == "https") m.optString("uri").trimEnd('/') else null
            }.take(8)
        }.getOrDefault(emptyList())
        return (found + fallback).distinct().also { hosts = it }
    }

    private const val YT_API = "https://blancstudios.vercel.app/api/yt-search"

    /** Official YouTube search through the website's /api/yt-search (only embeddable videos). Null when it is not available. */
    private var ytDownUntil = 0L
    private suspend fun yt(q: String, live: Boolean, music: Boolean): List<Video>? = withContext(Dispatchers.IO) {
        if (System.currentTimeMillis() < ytDownUntil) return@withContext null
        runCatching {
            val body = JSONObject().put("q", q).put("live", live).put("music", music).toString()
            http.newCall(Request.Builder().url(YT_API).post(okhttp3.RequestBody.create("application/json".toMediaType(), body)).build()).execute().use { r ->
                if (!r.isSuccessful) { if (r.code == 503) ytDownUntil = System.currentTimeMillis() + 10 * 60_000; return@use null }
                val arr = JSONObject(r.body!!.string()).getJSONArray("videos")
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("id"); if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) return@mapNotNull null
                    Video(id, o.optString("title"), o.optString("channel"), o.optInt("seconds"), o.optLong("views"), o.optBoolean("live"), o.optString("published"))
                }
            }
        }.getOrNull()
    }

    /** Keeps the feed on-topic: the word "minecraft" is always part of the query, and results must mention it. */
    suspend fun search(raw: String, live: Boolean, edition: String?): List<Video> {
        val base = raw.trim().ifBlank { "gameplay" }
        var q = if (base.contains("minecraft", true)) base else "minecraft $base"
        if (edition != null && !q.contains(edition, true)) q += " $edition"
        val keep = { v: Video -> v.title.contains("minecraft", true) || v.channel.contains("minecraft", true) || v.title.contains("mcpe", true) }
        yt(q, live, false)?.let { return it.filter(keep) }
        return invidious(q, live).filter(keep)
    }

    /** Songs from YouTube (music category), played through YouTube's own embedded player. */
    suspend fun music(raw: String): List<Video> {
        val q = raw.trim().ifBlank { "top songs" }
        yt(q, false, true)?.let { return it }
        return invidious(q, false)
    }

    private val piped = listOf("https://pipedapi.kavin.rocks", "https://pipedapi.adminforge.de", "https://api.piped.private.coffee")

    /** Keyless search: Invidious and Piped public instances are asked in parallel, the first useful answer wins. */
    private suspend fun invidious(q: String, live: Boolean): List<Video> = withContext(Dispatchers.IO) {
        val enc = URLEncoder.encode(q, "UTF-8")
        val invPath = "/api/v1/search?type=video&sort_by=relevance&q=$enc" + if (live) "&features=live" else ""
        val fns: List<() -> List<Video>> =
            instances().take(4).map { h -> { val arr = JSONArray(get(h + invPath)); (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::video) } } } +
            piped.map { h -> { parsePiped(get("$h/search?q=$enc&filter=videos")) } }
        val ch = kotlinx.coroutines.channels.Channel<List<Video>?>(fns.size)
        val jobs = fns.map { f -> raceScope.launch { ch.send(runCatching { f().filter { !live || it.live } }.getOrNull()) } }
        var best: List<Video>? = null
        repeat(fns.size) {
            val r = ch.receive()
            if (r != null) {
                if (r.isNotEmpty()) { jobs.forEach { it.cancel() }; return@withContext r }
                best = best ?: r
            }
        }
        best ?: throw java.io.IOException("Video search is unreachable right now. Try again in a minute.")
    }

    private fun parsePiped(json: String): List<Video> {
        val arr = JSONObject(json).getJSONArray("items")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = Regex("v=([A-Za-z0-9_-]{11})").find(o.optString("url"))?.groupValues?.get(1) ?: return@mapNotNull null
            val d = o.optInt("duration", 0)
            Video(id, o.optString("title"), o.optString("uploaderName"), d.coerceAtLeast(0), o.optLong("views"), d < 0, o.optString("uploadedDate"))
        }
    }

    private fun video(o: JSONObject): Video? {
        if (o.optString("type") != "video") return null
        val id = o.optString("videoId"); if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) return null
        return Video(id, o.optString("title"), o.optString("author"), o.optInt("lengthSeconds"), o.optLong("viewCount"), o.optBoolean("liveNow"), o.optString("publishedText"))
    }

    /** Blanc's own picks and streams, edited from public/feed.json in the website repo. */
    suspend fun official(): List<Video> = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONObject(get("https://raw.githubusercontent.com/anjalifredy-ai/Blanc-Web/feature/initial-site/public/feed.json")).getJSONArray("videos")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id"); if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) return@mapNotNull null
                Video(id, o.optString("title").take(120), o.optString("channel", "Blanc"), 0, 0, o.optBoolean("live"), "")
            }
        }.getOrDefault(emptyList())
    }

    suspend fun thumb(id: String): Bitmap? {
        thumbs.get(id)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                http.newCall(Request.Builder().url("https://i.ytimg.com/vi/$id/mqdefault.jpg").build()).execute().use { r ->
                    r.body?.bytes()?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                }
            }.getOrNull()?.also { thumbs.put(id, it) }
        }
    }
}
