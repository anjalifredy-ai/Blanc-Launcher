package net.kdt.pojavlaunch.aerix.vc

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class VcRoom(val id: String, val title: String, val topic: String, val kind: String, val official: Boolean, val owner: String)
data class VcGroup(val code: String, val name: String)

/** Rooms, groups and tokens. Rooms live in Supabase (vc_* functions); the join token comes from the website's /api/vc-token. */
object VcApi {
    private const val BASE = "https://xsqdjnbjzlcxzbgruutt.supabase.co"
    private const val KEY = "sb_publishable_UXFNH-BRJeojOlm4ZWTb3g_x_EE2EAc"
    private const val TOKEN_URL = "https://blancstudios.vercel.app/api/vc-token"
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private val json = "application/json".toMediaType()

    private fun prefs(c: Context) = c.getSharedPreferences("blanc_vc", Context.MODE_PRIVATE)

    fun deviceId(c: Context): String = prefs(c).getString("dev", null) ?: UUID.randomUUID().toString().replace("-", "").also { prefs(c).edit().putString("dev", it).apply() }

    /** Secret that proves this device owns a room; only its hash is stored on the server. */
    fun ownerKey(c: Context, roomId: String): String = runCatching { JSONObject(prefs(c).getString("keys", "{}")!!).optString(roomId) }.getOrDefault("")
    private fun saveKey(c: Context, roomId: String, key: String) {
        val o = runCatching { JSONObject(prefs(c).getString("keys", "{}")!!) }.getOrDefault(JSONObject())
        prefs(c).edit().putString("keys", o.put(roomId, key).toString()).apply()
    }
    fun newKey(): String = UUID.randomUUID().toString().replace("-", "")

    fun myGroupCodes(c: Context): List<String> = prefs(c).getString("groups", "").orEmpty().split(",").filter { it.isNotBlank() }
    fun addGroupCode(c: Context, code: String) {
        val all = (myGroupCodes(c) + code.uppercase()).distinct()
        prefs(c).edit().putString("groups", all.joinToString(",")).apply()
    }
    fun removeGroupCode(c: Context, code: String) { prefs(c).edit().putString("groups", myGroupCodes(c).filter { it != code }.joinToString(",")).apply() }

    private suspend fun rpc(fn: String, body: JSONObject): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$BASE/rest/v1/rpc/$fn").header("apikey", KEY).header("Authorization", "Bearer $KEY")
            .post(body.toString().toRequestBody(json)).build()
        http.newCall(req).execute().use {
            val t = it.body?.string().orEmpty()
            if (!it.isSuccessful) error(if (t.contains("group not found")) "Group not found." else "Voice is not set up yet (run supabase/blanc_vc.sql).")
            t
        }
    }

    private fun rooms(t: String): List<VcRoom> {
        val a = JSONArray(t)
        return (0 until a.length()).map { i -> a.getJSONObject(i).let { VcRoom(it.getString("id"), it.optString("title"), it.optString("topic"), it.optString("kind", "vc"), it.optBoolean("official"), it.optString("owner")) } }
    }

    suspend fun list(group: String? = null, kind: String = "vc", official: Boolean = false): List<VcRoom> =
        rooms(rpc("vc_list_rooms", JSONObject().put("p_group", group ?: JSONObject.NULL).put("p_kind", kind).put("p_official", official)))

    suspend fun create(c: Context, title: String, topic: String, kind: String, owner: String, group: String? = null): VcRoom {
        val key = newKey()
        val r = JSONObject(rpc("vc_create_room", JSONObject().put("p_title", title).put("p_topic", topic).put("p_kind", kind).put("p_owner", owner).put("p_key", key).put("p_group", group ?: JSONObject.NULL)))
        val id = r.getString("id"); saveKey(c, id, key)
        return VcRoom(id, title, topic, kind, false, owner)
    }

    suspend fun update(c: Context, id: String, title: String, topic: String) =
        rpc("vc_update_room", JSONObject().put("p_id", id).put("p_key", ownerKey(c, id)).put("p_title", title).put("p_topic", topic)) == "true"
    suspend fun delete(c: Context, id: String) = rpc("vc_delete_room", JSONObject().put("p_id", id).put("p_key", ownerKey(c, id))) == "true"
    suspend fun touch(c: Context, id: String) { runCatching { rpc("vc_touch", JSONObject().put("p_id", id).put("p_key", ownerKey(c, id))) } }

    suspend fun createGroup(c: Context, name: String): VcGroup {
        val r = JSONObject(rpc("vc_create_group", JSONObject().put("p_name", name).put("p_key", newKey())))
        return VcGroup(r.getString("code"), name).also { addGroupCode(c, it.code) }
    }

    suspend fun groups(codes: List<String>): List<VcGroup> {
        if (codes.isEmpty()) return emptyList()
        val a = JSONArray(rpc("vc_groups_by_code", JSONObject().put("p_codes", JSONArray(codes))))
        return (0 until a.length()).map { a.getJSONObject(it).let { g -> VcGroup(g.getString("code"), g.getString("name")) } }
    }

    class Token(val token: String, val url: String, val canPublish: Boolean, val owner: Boolean)

    suspend fun token(c: Context, room: VcRoom, name: String): Token = withContext(Dispatchers.IO) {
        val body = JSONObject().put("room", room.id).put("identity", name.take(20) + "#" + deviceId(c).take(10)).put("name", name).put("ownerKey", ownerKey(c, room.id))
        http.newCall(Request.Builder().url(TOKEN_URL).post(body.toString().toRequestBody(json)).build()).execute().use {
            val t = it.body?.string().orEmpty()
            val o = runCatching { JSONObject(t) }.getOrDefault(JSONObject())
            if (!it.isSuccessful) error(o.optString("error", "Could not join (HTTP ${it.code})."))
            Token(o.getString("token"), o.getString("url"), o.optBoolean("canPublish", true), o.optBoolean("owner"))
        }
    }
}
