package net.kdt.pojavlaunch.aerix.worldshare

import net.kdt.pojavlaunch.aerix.social.SocialRealtime
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Lets players join a Paper server with a different Minecraft version than the server's, the way big public
 * servers do: ViaVersion (newer clients), ViaBackwards (older clients) and ViaRewind (1.8-era clients).
 * Each is fetched from Modrinth (latest release for Paper), checksum verified, and never replaces a jar
 * that is already there.
 */
object ViaInstaller {
    private val PROJECTS = listOf("viaversion", "viabackwards", "viarewind")

    private fun get(url: String): ByteArray {
        val req = Request.Builder().url(url).header("User-Agent", "BlancLauncher/1.0 Via").build()
        SocialRealtime.restClient.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val body = r.body ?: throw IOException("empty")
            if (body.contentLength() > 20_000_000) throw IOException("too large")
            return body.bytes().also { if (it.size > 20_000_000) throw IOException("too large") }
        }
    }

    private fun has(plugins: File, slug: String) =
        plugins.listFiles()?.any { it.isFile && it.name.lowercase().replace("-", "").contains(slug) } == true

    fun installedIn(serverDir: File): Boolean = has(File(serverDir, "plugins"), "viaversion")

    /** Returns the names of the plugins added. */
    fun install(serverDir: File): List<String> {
        val plugins = File(serverDir, "plugins").apply { mkdirs() }
        val loaders = URLEncoder.encode("[\"paper\"]", "UTF-8")
        val added = ArrayList<String>()
        for (slug in PROJECTS) {
            if (has(plugins, slug)) continue
            val versions = JSONArray(String(get("https://api.modrinth.com/v2/project/$slug/version?loaders=$loaders")))
            val v = (0 until versions.length()).map { versions.getJSONObject(it) }
                .firstOrNull { it.optString("version_type") == "release" } ?: continue
            val files = v.getJSONArray("files")
            val item = (0 until files.length()).map { files.getJSONObject(it) }.firstOrNull { it.optBoolean("primary") } ?: files.getJSONObject(0)
            val url = item.optString("url"); val name = item.optString("filename")
            val hash = item.optJSONObject("hashes")?.optString("sha512").orEmpty()
            if (!url.startsWith("https://cdn.modrinth.com/") || name != File(name).name || !name.endsWith(".jar") || !hash.matches(Regex("[a-fA-F0-9]{128}")))
                throw IOException("Unexpected download for $slug")
            val data = get(url)
            val actual = MessageDigest.getInstance("SHA-512").digest(data).joinToString("") { "%02x".format(it.toInt() and 255) }
            if (!actual.equals(hash, ignoreCase = true)) throw IOException("Checksum mismatch for $slug")
            File(plugins, name).writeBytes(data)
            added.add(slug)
        }
        if (added.isEmpty() && !installedIn(serverDir)) throw IOException("Could not find the plugins")
        return added
    }
}
