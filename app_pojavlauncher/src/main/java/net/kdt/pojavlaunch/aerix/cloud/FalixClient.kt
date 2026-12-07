package net.kdt.pojavlaunch.aerix.cloud

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Client for the FalixNodes client API v2 (https://client.falixnodes.net/api/v2), using the user's own
 * `flx_live_...` key. Parsing is deliberately forgiving because the docs show no full example bodies.
 */
object FalixClient {
    const val BASE = "https://client.falixnodes.net/api/v2"
    fun isFalixKey(key: String) = key.trim().startsWith("flx_live_")

    private fun call(key: String, method: String, path: String, body: String? = null): String {
        val c = URL("$BASE$path").openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 8000; c.readTimeout = 12000; c.instanceFollowRedirects = false
        c.setRequestProperty("Authorization", "Bearer ${key.trim()}")
        c.setRequestProperty("Accept", "application/json")
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
        val code = c.responseCode
        if (code == 401 || code == 403) {
            val detail = runCatching { c.errorStream?.bufferedReader()?.readText().orEmpty().take(300) }.getOrDefault("")
            throw IOException("Falix $code on " + path.substringBefore('?') + (if (detail.isNotEmpty()) ": $detail" else " (key invalid or missing permission)"))
        }
        if (code == 404) throw IOException("Not found on Falix (" + path.substringBefore('?') + ")")
        if (code == 429) throw IOException("Falix says slow down. Try again in a moment")
        if (code !in 200..299) {
            val detail = runCatching { c.errorStream?.bufferedReader()?.readText().orEmpty().take(300) }.getOrDefault("")
            throw IOException("Falix error $code" + if (detail.isNotEmpty()) ": $detail" else "")
        }
        return c.inputStream.bufferedReader().readText()
    }

    private fun idOf(o: JSONObject): String = listOf("id", "server_id", "identifier", "uuid").firstNotNullOfOrNull { k -> o.opt(k)?.toString()?.takeIf { it.isNotEmpty() && it != "null" } }.orEmpty()

    private fun addressOf(o: JSONObject): String {
        for (k in listOf("address", "connection_address", "connect_address", "domain", "hostname")) {
            val v = o.optString(k); if (v.isNotEmpty() && v != "null") return v
        }
        val ip = o.optString("ip"); val port = o.optInt("port", 0)
        return if (ip.isNotEmpty() && ip != "null" && port > 0) "$ip:$port" else ""
    }

    fun list(key: String): List<CloudServer> {
        val root = JSONObject(call(key, "GET", "/servers?limit=50&include=status"))
        val d = root.opt("data")
        val arr: JSONArray = when (d) {
            is JSONArray -> d
            is JSONObject -> d.optJSONArray("items") ?: d.optJSONArray("servers") ?: JSONArray()
            else -> JSONArray()
        }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = idOf(o); if (id.isEmpty()) return@mapNotNull null
            CloudServer(id, o.optString("name", "Server"), addressOf(o).ifEmpty { portsAddress(key, id) })
        }
    }

    /** Public join address from GET /servers/{id}/ports ("display_address"), or empty if unavailable. */
    private fun portsAddress(key: String, id: String): String = runCatching {
        val d = JSONObject(call(key, "GET", "/servers/$id/ports")).opt("data")
        val arr = when (d) { is JSONArray -> d; is JSONObject -> d.optJSONArray("items") ?: d.optJSONArray("ports") ?: JSONArray(); else -> JSONArray() }
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("display_address")?.takeIf { a -> a.isNotEmpty() && a != "null" } }.firstOrNull().orEmpty()
    }.getOrDefault("")

    fun state(key: String, id: String): CloudState {
        val d = JSONObject(call(key, "GET", "/servers/$id/status")).opt("data")
        val o = d as? JSONObject
        val st = o?.optString("state").orEmpty().ifEmpty { o?.optString("status").orEmpty() }.ifEmpty { "unknown" }
        return CloudState(st, 0L, 0.0)
    }

    /** signal: start, stop, restart or kill. */
    fun power(key: String, id: String, signal: String) { call(key, "POST", "/servers/$id/power", JSONObject().put("signal", signal).toString()) }

    fun command(key: String, id: String, cmd: String) {
        if (cmd.contains('\n')) throw IOException("One line only")
        call(key, "POST", "/servers/$id/commands", JSONObject().put("command", cmd).toString())
    }

    fun log(key: String, id: String): String {
        val raw = call(key, "GET", "/servers/$id/files/content?path=" + URLEncoder.encode("/logs/latest.log", "UTF-8") + "&tail=true&length=65536")
        val text = runCatching {
            val d = JSONObject(raw).opt("data")
            when (d) { is String -> d; is JSONObject -> d.optString("content", raw); else -> raw }
        }.getOrDefault(raw)
        return text.takeLast(6000)
    }

    class App(val id: String, val name: String)

    private fun arrayOf(raw: String): JSONArray {
        val t = raw.trim()
        if (t.startsWith("[")) return JSONArray(t)
        val o = JSONObject(t)
        for (k in listOf("data", "applications", "items", "results", "properties", "servers")) o.optJSONArray(k)?.let { return it }
        return JSONArray()
    }

    /** Software the free plan can create (Paper, Fabric, ...). */
    fun apps(key: String): List<App> {
        val a = arrayOf(call(key, "GET", "/applications?kind=game&free_tier=true"))
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val id = listOf("id", "slug", "key", "name").firstNotNullOfOrNull { k -> o.optString(k).takeIf { it.isNotEmpty() } } ?: return@mapNotNull null
            App(id, o.optString("name").ifEmpty { id })
        }
    }

    /** Starts server creation on the user's own free plan and returns the job id. Errors carry Falix's own field messages. */
    fun create(key: String, name: String, app: String, version: String): String {
        val b = JSONObject().put("name", name).put("application", app)
        if (version.isNotBlank()) b.put("version", version.trim())
        val raw = call(key, "POST", "/servers", b.toString())
        val o = runCatching { JSONObject(raw) }.getOrNull()
        return o?.let { j -> listOf("job_id", "id").firstNotNullOfOrNull { k -> j.optString(k).takeIf { it.isNotEmpty() } } ?: j.optJSONObject("data")?.let { idOf(it) } }.orEmpty()
    }

    fun createStatus(key: String, job: String): String {
        val o = JSONObject(call(key, "GET", "/account/servers/create-jobs/$job"))
        val d = o.optJSONObject("data") ?: o
        return listOf("status", "state", "message").firstNotNullOfOrNull { k -> d.optString(k).takeIf { it.isNotEmpty() } } ?: "working"
    }

    fun properties(key: String, id: String): Map<String, String> {
        val a = arrayOf(call(key, "GET", "/servers/$id/properties"))
        val m = LinkedHashMap<String, String>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val k = o.optString("key").ifEmpty { o.optString("name") }
            if (k.isNotEmpty()) m[k] = o.opt("value")?.toString().orEmpty()
        }
        return m
    }

    fun setProperties(key: String, id: String, values: Map<String, String>) {
        val inner = JSONObject(); values.forEach { (k, v) -> inner.put(k, v) }
        try {
            call(key, "PUT", "/servers/$id/properties", JSONObject().put("properties", inner).toString())
        } catch (first: IOException) {
            // The docs do not show the body shape; fall back to a flat object.
            call(key, "PUT", "/servers/$id/properties", inner.toString())
        }
    }

    /** Uploads a 64x64 PNG as server-icon.png through Falix's signed upload URL. */
    fun uploadIcon(key: String, id: String, png: ByteArray) {
        val raw = call(key, "POST", "/servers/$id/files/upload", JSONObject().put("directory", "/").toString())
        val o = JSONObject(raw); val d = o.optJSONObject("data") ?: o
        var url = d.optString("url")
        if (!url.startsWith("https://")) throw IOException("Falix did not return an upload address")
        url += (if (url.contains("?")) "&" else "?") + "directory=" + URLEncoder.encode("/", "UTF-8")
        val boundary = "----blanc" + System.currentTimeMillis()
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10000; c.readTimeout = 20000
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        c.outputStream.use { out ->
            out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"files\"; filename=\"server-icon.png\"\r\nContent-Type: image/png\r\n\r\n").toByteArray())
            out.write(png)
            out.write("\r\n--$boundary--\r\n".toByteArray())
        }
        if (c.responseCode !in 200..299) throw IOException("Upload failed (${c.responseCode})")
    }

    /** Installs a plugin from Modrinth by project slug onto the server. */
    fun installPlugin(key: String, id: String, slug: String) {
        val b = JSONObject().put("type", "plugin").put("source", "modrinth").put("project_id", slug)
        call(key, "POST", "/servers/$id/addons/install", b.toString())
    }
}
