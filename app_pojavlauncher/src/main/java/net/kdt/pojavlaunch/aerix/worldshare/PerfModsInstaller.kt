package net.kdt.pojavlaunch.aerix.worldshare

import net.kdt.pojavlaunch.aerix.social.SocialRealtime
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Pure-Java Fabric performance mods (no OpenGL needs, so they are safe on every phone renderer).
 * Resolved per game version from Modrinth, checksum-verified, never replacing an existing file.
 * Any failure is swallowed: a missing optimisation must never block an install or a launch.
 */
object PerfModsInstaller {
    private val projects = listOf("lithium", "ferrite-core", "modernfix")

    private fun get(url: String): ByteArray {
        val req = Request.Builder().url(url).header("User-Agent", "BlancLauncher/1.0 PerfMods").build()
        SocialRealtime.restClient.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val body = r.body ?: throw IOException("empty")
            if (body.contentLength() > 12_000_000) throw IOException("too large")
            return body.bytes().also { if (it.size > 12_000_000) throw IOException("too large") }
        }
    }

    private fun hasMod(mods: File, slug: String): Boolean =
        mods.listFiles()?.any { it.isFile && it.name.lowercase().replace("_", "-").contains(slug) } == true

    /** Returns the names of mods that were added. */
    fun install(gameDir: File, mcVersion: String): List<String> {
        val mods = File(gameDir, "mods").apply { mkdirs() }
        val added = mutableListOf<String>()
        val loader = URLEncoder.encode("[\"fabric\"]", "UTF-8")
        val game = URLEncoder.encode("[\"$mcVersion\"]", "UTF-8")
        for (slug in projects) {
            runCatching {
                if (hasMod(mods, slug)) return@runCatching
                val versions = JSONArray(String(get("https://api.modrinth.com/v2/project/$slug/version?loaders=$loader&game_versions=$game")))
                if (versions.length() == 0) return@runCatching
                val files = versions.getJSONObject(0).getJSONArray("files")
                val item = (0 until files.length()).map { files.getJSONObject(it) }.firstOrNull { it.optBoolean("primary") } ?: return@runCatching
                val url = item.optString("url"); val name = item.optString("filename")
                val hash = item.optJSONObject("hashes")?.optString("sha512").orEmpty()
                if (!url.startsWith("https://cdn.modrinth.com/") || name != File(name).name || !name.endsWith(".jar") || !hash.matches(Regex("[a-fA-F0-9]{128}"))) return@runCatching
                val data = get(url)
                val actual = MessageDigest.getInstance("SHA-512").digest(data).joinToString("") { "%02x".format(it.toInt() and 255) }
                if (!actual.equals(hash, ignoreCase = true)) return@runCatching
                val dst = File(mods, name)
                if (dst.exists()) return@runCatching
                dst.writeBytes(data); added += slug
            }
        }
        return added
    }
}
