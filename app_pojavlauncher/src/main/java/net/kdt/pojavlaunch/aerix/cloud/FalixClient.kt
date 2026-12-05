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
        if (code == 401 || code == 403) throw IOException("Falix rejected the API key (or it lacks permission)")
        if (code == 404) throw IOException("Not found on Falix")
        if (code == 429) throw IOException("Falix says slow down. Try again in a moment")
        if (code !in 200..299) throw IOException("Falix error $code")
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
}
