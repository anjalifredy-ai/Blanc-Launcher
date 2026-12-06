package net.kdt.pojavlaunch.aerix.worldshare

import net.kdt.pojavlaunch.aerix.social.SocialRealtime
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Adds playit.gg's own plugin ("Playit Companion", MIT) to a Paper server so it gets a public address
 * without any port forwarding. Resolved from Modrinth for the server's exact game version, checksum
 * verified, never replacing an existing file. Throws a readable message on failure; the caller shows it.
 */
object PlayitInstaller {
    private const val SLUG = "playit-companion"

    private fun get(url: String): ByteArray {
        val req = Request.Builder().url(url).header("User-Agent", "BlancLauncher/1.0 Playit").build()
        SocialRealtime.restClient.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val body = r.body ?: throw IOException("empty")
            if (body.contentLength() > 12_000_000) throw IOException("too large")
            return body.bytes().also { if (it.size > 12_000_000) throw IOException("too large") }
        }
    }

    fun installedIn(serverDir: File): Boolean =
        File(serverDir, "plugins").listFiles()?.any { it.isFile && it.name.lowercase().contains("playit") } == true

    /** Returns the installed file name. */
    fun install(serverDir: File, mcVersion: String): String {
        val plugins = File(serverDir, "plugins").apply { mkdirs() }
        if (installedIn(serverDir)) return "already installed"
        val loaders = URLEncoder.encode("[\"paper\",\"spigot\",\"bukkit\"]", "UTF-8")
        val game = URLEncoder.encode("[\"$mcVersion\"]", "UTF-8")
        var versions = JSONArray(String(get("https://api.modrinth.com/v2/project/$SLUG/version?loaders=$loaders&game_versions=$game")))
        // Newer Minecraft/Paper builds (like 26.x) are often not listed yet. The plugin only uses Paper's stable API,
        // so fall back to its newest release; the server just skips it with a console message if it truly cannot load.
        if (versions.length() == 0) versions = JSONArray(String(get("https://api.modrinth.com/v2/project/$SLUG/version?loaders=$loaders")))
        if (versions.length() == 0) throw IOException("Could not find the playit plugin")
        val files = versions.getJSONObject(0).getJSONArray("files")
        val item = (0 until files.length()).map { files.getJSONObject(it) }.firstOrNull { it.optBoolean("primary") }
            ?: files.getJSONObject(0)
        val url = item.optString("url"); val name = item.optString("filename")
        val hash = item.optJSONObject("hashes")?.optString("sha512").orEmpty()
        if (!url.startsWith("https://cdn.modrinth.com/") || name != File(name).name || !name.endsWith(".jar") || !hash.matches(Regex("[a-fA-F0-9]{128}")))
            throw IOException("Unexpected download")
        val data = get(url)
        val actual = MessageDigest.getInstance("SHA-512").digest(data).joinToString("") { "%02x".format(it.toInt() and 255) }
        if (!actual.equals(hash, ignoreCase = true)) throw IOException("Checksum mismatch")
        File(plugins, name).writeBytes(data)
        return name
    }

    private val claimRe = Regex("https://playit\\.gg/\\S+")
    private val addrRe = Regex("\\b[a-z0-9][a-z0-9.-]*\\.(?:joinmc\\.link|playit\\.plus|ply\\.gg|gl\\.at\\.ply\\.gg)(?::\\d{2,5})?", RegexOption.IGNORE_CASE)

    /** Newest claim link in the console, or null once an address has been handed out. */
    fun claimLink(console: String): String? {
        var link: String? = null
        console.lineSequence().forEach { l ->
            claimRe.find(l)?.let { link = it.value.trimEnd('.', ',', ')') }
            if (addrRe.containsMatchIn(l)) link = null
        }
        return link
    }

    fun address(console: String): String? {
        var a: String? = null
        console.lineSequence().forEach { l -> addrRe.find(l)?.let { a = it.value } }
        return a
    }
}
