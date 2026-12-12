package net.kdt.pojavlaunch.aerix.cloud

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Publishes the player's skin and cape frames so other Blanc players see them in game.
 * The bridge mod reads them back by player name. Uses the same public project as [BlancCloud].
 */
object BlancLooks {
    private const val URL_BASE = "https://xsqdjnbjzlcxzbgruutt.supabase.co"
    private const val KEY = "sb_publishable_UXFNH-BRJeojOlm4ZWTb3g_x_EE2EAc"
    @Volatile var lastStatus: String = "not published yet"

    private fun token(c: Context): String {
        val p = c.getSharedPreferences("blanc_cloud", Context.MODE_PRIVATE)
        return p.getString("looks_token", null) ?: (UUID.randomUUID().toString() + UUID.randomUUID().toString().take(8))
            .also { p.edit().putString("looks_token", it).apply() }
    }

    /** Call off the main thread. [gameDir] supplies the cape frames the launcher wrote for the game. */
    fun publish(c: Context, name: String, skinPng: ByteArray?, slim: Boolean, gameDir: File?) {
        runCatching {
            if (skinPng == null || skinPng.size > 40_000) { lastStatus = "no custom skin to publish"; return }
            val frames = (0 until 16).mapNotNull { i ->
                File(gameDir, "config/aerix_cape_frames/frame_%02d.png".format(i)).takeIf { it.isFile && it.length() < 40_000 }
                    ?.let { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
            }.joinToString("|")
            val body = JSONObject().put("p_name", name).put("p_token", token(c)).put("p_slim", slim)
                .put("p_skin", Base64.encodeToString(skinPng, Base64.NO_WRAP)).put("p_frames", frames)
            val con = URL("$URL_BASE/rest/v1/rpc/blanc_look_put").openConnection() as HttpURLConnection
            con.requestMethod = "POST"; con.connectTimeout = 8000; con.readTimeout = 12000; con.doOutput = true
            con.setRequestProperty("apikey", KEY); con.setRequestProperty("Authorization", "Bearer $KEY")
            con.setRequestProperty("Content-Type", "application/json")
            con.outputStream.use { it.write(body.toString().toByteArray()) }
            lastStatus = if (con.responseCode in 200..299) con.inputStream.bufferedReader().readText().trim('"', ' ', '\n') else "http ${con.responseCode}"
        }.onFailure { lastStatus = "failed: ${it.javaClass.simpleName}" }
    }
}
