package net.kdt.pojavlaunch.aerix.cloud

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One server of a Pterodactyl-style panel, as the panel's client API describes it. */
class CloudServer(val id: String, val name: String, val address: String)

class CloudState(val state: String, val memoryMb: Long, val cpu: Double)

/**
 * Minimal client for the Pterodactyl client API (the panel software behind many Minecraft hosts).
 * The user brings their own panel URL and API key; nothing here creates accounts or servers.
 * The key is only ever sent to the panel URL the user typed, over https.
 */
object PteroClient {
    fun normalize(raw: String): String {
        var u = raw.trim().trimEnd('/')
        if (u.startsWith("http://")) throw IOException("Use an https:// panel address")
        if (!u.startsWith("https://")) u = "https://$u"
        if (URL(u).host.isNullOrEmpty()) throw IOException("Bad panel address")
        return u
    }

    private fun call(base: String, key: String, method: String, path: String, body: String? = null): String {
        val c = URL("$base/api/client$path").openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 8000; c.readTimeout = 12000
        c.instanceFollowRedirects = false
        c.setRequestProperty("Authorization", "Bearer $key")
        c.setRequestProperty("Accept", "application/json")
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
        val code = c.responseCode
        if (code == 401 || code == 403) throw IOException("The panel rejected the API key")
        if (code == 404) throw IOException("Not found on the panel")
        if (code !in 200..299) throw IOException("Panel error $code")
        return c.inputStream.bufferedReader().readText()
    }

    fun list(base: String, key: String): List<CloudServer> {
        val data = JSONObject(call(base, key, "GET", "")).optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val a = data.getJSONObject(i).optJSONObject("attributes") ?: return@mapNotNull null
            val allocs = a.optJSONObject("relationships")?.optJSONObject("allocations")?.optJSONArray("data")
            var addr = ""
            if (allocs != null && allocs.length() > 0) {
                val all = (0 until allocs.length()).map { allocs.getJSONObject(it).getJSONObject("attributes") }
                val p = all.firstOrNull { it.optBoolean("is_default") } ?: all[0]
                val host = p.optString("ip_alias").ifEmpty { p.optString("ip") }
                addr = "$host:${p.optInt("port")}"
            }
            CloudServer(a.optString("identifier"), a.optString("name"), addr)
        }
    }

    fun state(base: String, key: String, id: String): CloudState {
        val a = JSONObject(call(base, key, "GET", "/servers/$id/resources")).getJSONObject("attributes")
        val r = a.optJSONObject("resources")
        return CloudState(a.optString("current_state", "unknown"), (r?.optLong("memory_bytes") ?: 0L) / 1_048_576L, r?.optDouble("cpu_absolute") ?: 0.0)
    }

    /** signal: start, stop, restart or kill. */
    fun power(base: String, key: String, id: String, signal: String) {
        call(base, key, "POST", "/servers/$id/power", JSONObject().put("signal", signal).toString())
    }

    fun command(base: String, key: String, id: String, cmd: String) {
        call(base, key, "POST", "/servers/$id/command", JSONObject().put("command", cmd).toString())
    }

    /** Last part of the server log (logs/latest.log). */
    fun log(base: String, key: String, id: String): String {
        val t = call(base, key, "GET", "/servers/$id/files/contents?file=" + URLEncoder.encode("/logs/latest.log", "UTF-8"))
        return t.takeLast(6000)
    }
}
