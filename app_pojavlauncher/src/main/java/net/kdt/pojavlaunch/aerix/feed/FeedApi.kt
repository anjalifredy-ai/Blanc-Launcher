package net.kdt.pojavlaunch.aerix.feed

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    /** Keeps the feed on-topic: the word "minecraft" is always part of the query, and results must mention it. */
    suspend fun search(raw: String, live: Boolean, edition: String?): List<Video> = withContext(Dispatchers.IO) {
        val base = raw.trim().ifBlank { "gameplay" }
        var q = if (base.contains("minecraft", true)) base else "minecraft $base"
        if (edition != null && !q.contains(edition, true)) q += " $edition"
        val path = "/api/v1/search?type=video&sort_by=relevance&q=" + URLEncoder.encode(q, "UTF-8") + if (live) "&features=live" else ""
        val hostList = instances().take(5)
        val ch = kotlinx.coroutines.channels.Channel<List<Video>?>(hostList.size)
        val jobs = hostList.map { h ->
            raceScope.launch {
                ch.send(runCatching {
                    val arr = JSONArray(get(h + path))
                    (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::video) }
                        .filter { it.title.contains("minecraft", true) || it.channel.contains("minecraft", true) || it.title.contains("mcpe", true) }
                        .filter { !live || it.live }
                }.getOrNull())
            }
        }
        var best: List<Video>? = null
        repeat(hostList.size) {
            val r = ch.receive()
            if (r != null) {
                if (r.isNotEmpty()) { jobs.forEach { it.cancel() }; return@withContext r }
                best = best ?: r
            }
        }
        best ?: throw java.io.IOException("Video search is unreachable right now. Try again in a minute.")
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
