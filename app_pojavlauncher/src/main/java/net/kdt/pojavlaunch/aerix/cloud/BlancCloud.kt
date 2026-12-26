package net.kdt.pojavlaunch.aerix.cloud

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Blanc Cloud: a stable `name.blanc` that always points at a realm's newest address.
 * Talks to two Supabase functions only (see supabase/blanc_cloud.sql). The key below is the
 * public publishable key; the database exposes nothing but those functions.
 */
object BlancCloud {
    private const val URL_BASE = "https://xsqdjnbjzlcxzbgruutt.supabase.co"
    private const val KEY = "sb_publishable_UXFNH-BRJeojOlm4ZWTb3g_x_EE2EAc"

    fun slug(raw: String): String = raw.lowercase().removeSuffix(".blanc").replace(Regex("[^a-z0-9-]+"), "-").trim('-').take(24)

    fun validName(raw: String): Boolean = Regex("^[a-z0-9-]{3,24}$").matches(slug(raw))

    private fun token(c: Context): String {
        val p = c.getSharedPreferences("blanc_cloud", Context.MODE_PRIVATE)
        return p.getString("token", null) ?: (UUID.randomUUID().toString() + UUID.randomUUID().toString().take(8)).also { p.edit().putString("token", it).apply() }
    }

    private fun rpc(fn: String, body: JSONObject): String? = runCatching {
        val c = URL("$URL_BASE/rest/v1/rpc/$fn").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 6000; c.readTimeout = 8000; c.doOutput = true
        c.setRequestProperty("apikey", KEY); c.setRequestProperty("Authorization", "Bearer $KEY")
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        if (c.responseCode !in 200..299) return@runCatching null
        c.inputStream.bufferedReader().readText().trim().trim('"').takeIf { it != "null" }
    }.getOrNull()

    /** "claimed", "ok", "taken", "bad" or null when offline. */
    fun publish(c: Context, name: String, address: String): String? =
        rpc("blanc_publish", JSONObject().put("p_name", slug(name)).put("p_token", token(c)).put("p_address", address))

    /** Same as [publish] but with an explicit token (a room code made by the in-game mod owns its own token). */
    fun publishWith(name: String, token: String, address: String): String? =
        rpc("blanc_publish", JSONObject().put("p_name", slug(name)).put("p_token", token).put("p_address", address))

    /** The realm's latest address, or null if the name is unknown or we are offline. */
    fun resolve(name: String): String? = rpc("blanc_resolve", JSONObject().put("p_name", slug(name)))

    class PublicServer(val name: String, val address: String)

    /** Opt this name in or out of the public list shown on every player's Home. */
    fun setListed(c: Context, name: String, listed: Boolean): String? =
        rpc("blanc_set_listed", JSONObject().put("p_name", slug(name)).put("p_token", token(c)).put("p_listed", listed))

    /** Servers that opted in and were online recently. Empty when offline. */
    fun list(): List<PublicServer> = runCatching {
        val raw = rpcRaw("blanc_list", JSONObject()) ?: return@runCatching emptyList()
        val a = org.json.JSONArray(raw)
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            val n = o.optString("name"); val ad = o.optString("address")
            if (n.isNotEmpty() && ad.isNotEmpty()) PublicServer(n, ad) else null
        }
    }.getOrDefault(emptyList())

    private fun rpcRaw(fn: String, body: JSONObject): String? = runCatching {
        val c = URL("$URL_BASE/rest/v1/rpc/$fn").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 6000; c.readTimeout = 8000; c.doOutput = true
        c.setRequestProperty("apikey", KEY); c.setRequestProperty("Authorization", "Bearer $KEY")
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        if (c.responseCode !in 200..299) return@runCatching null
        c.inputStream.bufferedReader().readText()
    }.getOrNull()
}
