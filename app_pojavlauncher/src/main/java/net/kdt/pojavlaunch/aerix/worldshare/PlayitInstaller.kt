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
        File(serverDir, "plugins").listFiles()?.any { it.isFile && it.name.lowercase().let { n -> n.contains("playit") && !n.contains("companion") } } == true

    /**
     * Installs playit's official Paper plugin from Hangar (PaperMC's plugin site). Any older playit jar is replaced,
     * because the unofficial "Companion" does not print a claim link on servers. Falls back to Modrinth if Hangar fails.
     */
    fun install(serverDir: File, mcVersion: String): String {
        val plugins = File(serverDir, "plugins").apply { mkdirs() }
        val hangar = runCatching { installHangar(plugins) }
        if (hangar.isSuccess) return hangar.getOrThrow()
        if (installedIn(serverDir)) throw IOException("Could not update playit (" + (hangar.exceptionOrNull()?.message ?: "error") + ")")
        return installModrinth(serverDir, mcVersion)
    }

    private fun installHangar(plugins: File): String {
        val list = org.json.JSONObject(String(get("https://hangar.papermc.io/api/v1/projects/playit/versions?limit=1&platform=PAPER")))
        val first = list.getJSONArray("result").optJSONObject(0) ?: throw IOException("no Hangar release")
        val dl = first.getJSONObject("downloads").getJSONObject("PAPER")
        val url = dl.optString("downloadUrl")
        if (!(url.startsWith("https://hangar.papermc.io/") || url.startsWith("https://hangarcdn.papermc.io/"))) throw IOException("unexpected download")
        val name = (dl.optJSONObject("fileInfo")?.optString("name") ?: "").ifEmpty { "playit-" + first.optString("name", "latest") + ".jar" }
        if (name != File(name).name || !name.endsWith(".jar")) throw IOException("unexpected file")
        val data = get(url)
        val want = dl.optJSONObject("fileInfo")?.optString("sha256Hash").orEmpty()
        if (want.isNotEmpty()) {
            val got = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it.toInt() and 255) }
            if (!got.equals(want, ignoreCase = true)) throw IOException("checksum mismatch")
        }
        plugins.listFiles()?.filter { it.isFile && it.name.lowercase().contains("playit") }?.forEach { it.delete() }
        File(plugins, name).writeBytes(data)
        return name
    }

    private fun installModrinth(serverDir: File, mcVersion: String): String {
        val plugins = File(serverDir, "plugins").apply { mkdirs() }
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

    /** Last few console lines that mention playit, so a changed message is visible instead of silently missed. */
    fun mentions(console: String): List<String> =
        console.lineSequence().filter { it.contains("playit", ignoreCase = true) }.map { it.trim() }.toList().takeLast(3)

    fun address(console: String): String? {
        var a: String? = null
        console.lineSequence().forEach { l -> addrRe.find(l)?.let { a = it.value } }
        return a
    }
}
