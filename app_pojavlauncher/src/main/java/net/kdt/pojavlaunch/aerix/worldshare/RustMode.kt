package net.kdt.pojavlaunch.aerix.worldshare

import android.content.Context
import net.kdt.pojavlaunch.aerix.social.SocialRealtime
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * "Rust mode": a grungy rusted-metal UI resource pack (own artwork).
 * Optional mods come from Modrinth for the instance's own version and are checked
 * against Modrinth's hash. A mod that has no build for the version is simply skipped.
 */
object RustMode {
    private const val PACK = "Blanc-Rust-UI.zip"
    private val mods = emptyList<String>()

    fun enabled(c: Context) = c.getSharedPreferences("blanc_ui", Context.MODE_PRIVATE).getBoolean("rust_mode", false)
    fun setEnabled(c: Context, on: Boolean) { c.getSharedPreferences("blanc_ui", Context.MODE_PRIVATE).edit().putBoolean("rust_mode", on).apply() }

    private fun get(url: String): ByteArray {
        val req = Request.Builder().url(url).header("User-Agent", "BlancLauncher/1.0 RustMode").build()
        SocialRealtime.restClient.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val b = r.body ?: throw IOException("empty")
            if (b.contentLength() > 15_000_000) throw IOException("too large")
            return b.bytes()
        }
    }

    /** Resource pack: copied and switched on in options.txt. Safe to call on every launch. */
    fun applyPack(c: Context, gameDir: File) {
        removeOldBedrockPack(gameDir)
        runCatching {
            val packs = File(gameDir, "resourcepacks").apply { mkdirs() }
            val dst = File(packs, PACK)
            c.assets.open("blanc_rust_ui.zip").use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
            val opt = File(gameDir, "options.txt")
            val lines = if (opt.isFile) opt.readLines().toMutableList() else mutableListOf()
            val entry = "file/$PACK"
            val idx = lines.indexOfFirst { it.startsWith("resourcePacks:") }
            if (idx >= 0) {
                val list = lines[idx].removePrefix("resourcePacks:").trim().removePrefix("[").removeSuffix("]")
                    .split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
                if (list.none { it.trim('"') == entry }) { list += "\"$entry\""; lines[idx] = "resourcePacks:[" + list.joinToString(",") + "]" }
            } else lines += "resourcePacks:[\"vanilla\",\"$entry\"]"
            opt.writeText(lines.joinToString("\n") + "\n")
        }
    }

    /** The earlier Bedrock-style pack is gone for good: switch it off and delete it. */
    private fun removeOldBedrockPack(gameDir: File) {
        runCatching {
            val opt = File(gameDir, "options.txt")
            if (opt.isFile) opt.writeText(opt.readLines().joinToString("\n") { l ->
                if (!l.startsWith("resourcePacks:")) l else {
                    val list = l.removePrefix("resourcePacks:").trim().removePrefix("[").removeSuffix("]")
                        .split(",").map { it.trim() }.filter { it.isNotEmpty() && it.trim('"') != "file/Blanc-Bedrock-UI.zip" }
                    "resourcePacks:[" + list.joinToString(",") + "]"
                }
            } + "\n")
            File(gameDir, "resourcepacks/Blanc-Bedrock-UI.zip").delete()
        }
    }

    /** Takes Rust mode out again: the pack stays in the folder but is switched off. */
    fun removePack(gameDir: File) {
        removeOldBedrockPack(gameDir)
        runCatching {
            val opt = File(gameDir, "options.txt")
            if (!opt.isFile) return
            val out = opt.readLines().map { l ->
                if (!l.startsWith("resourcePacks:")) l else {
                    val list = l.removePrefix("resourcePacks:").trim().removePrefix("[").removeSuffix("]")
                        .split(",").map { it.trim() }.filter { it.isNotEmpty() && it.trim('"') != "file/$PACK" }
                    "resourcePacks:[" + list.joinToString(",") + "]"
                }
            }
            opt.writeText(out.joinToString("\n") + "\n")
            File(gameDir, "resourcepacks/$PACK").delete()
        }
    }

    private fun hasMod(dir: File, slug: String) =
        dir.listFiles()?.any { it.isFile && it.name.lowercase().replace("_", "-").contains(slug) } == true

    private fun fetchMod(dir: File, slug: String, mc: String, loader: String, depth: Int, added: MutableList<String>) {
        if (hasMod(dir, slug) || depth > 1) return
        val l = URLEncoder.encode("[\"$loader\"]", "UTF-8"); val g = URLEncoder.encode("[\"$mc\"]", "UTF-8")
        val versions = JSONArray(String(get("https://api.modrinth.com/v2/project/$slug/version?loaders=$l&game_versions=$g")))
        if (versions.length() == 0) return
        val v = versions.getJSONObject(0)
        val files = v.getJSONArray("files")
        val item = (0 until files.length()).map { files.getJSONObject(it) }.firstOrNull { it.optBoolean("primary") } ?: return
        val url = item.optString("url"); val name = item.optString("filename")
        val hash = item.optJSONObject("hashes")?.optString("sha512").orEmpty()
        if (!url.startsWith("https://cdn.modrinth.com/") || name != File(name).name || !name.endsWith(".jar") || !hash.matches(Regex("[a-fA-F0-9]{128}"))) return
        val data = get(url)
        val actual = MessageDigest.getInstance("SHA-512").digest(data).joinToString("") { "%02x".format(it.toInt() and 255) }
        if (!actual.equals(hash, true)) return
        val dst = File(dir, name)
        if (!dst.exists()) { dst.writeBytes(data); added += slug }
        // Required dependencies (Fabric API, a config library ...), one level deep.
        val deps = v.optJSONArray("dependencies") ?: return
        for (i in 0 until deps.length()) {
            val d = deps.getJSONObject(i)
            if (d.optString("dependency_type") == "required") {
                val pid = d.optString("project_id")
                if (pid.isNotEmpty()) runCatching { fetchMod(dir, pid, mc, loader, depth + 1, added) }
            }
        }
    }

    /** Downloads optional mods. Call off the main thread; every failure is swallowed. */
    fun installMods(gameDir: File, mcVersion: String, loader: String = "fabric"): List<String> {
        val dir = File(gameDir, "mods").apply { mkdirs() }
        val added = mutableListOf<String>()
        for (slug in mods) runCatching { fetchMod(dir, slug, mcVersion, loader, 0, added) }
        return added
    }
}
