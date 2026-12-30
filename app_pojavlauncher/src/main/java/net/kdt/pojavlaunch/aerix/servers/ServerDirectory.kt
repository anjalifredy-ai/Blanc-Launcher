package net.kdt.pojavlaunch.aerix.servers

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** [mode]: PREMIUM (needs a Mojang account), CRACKED (offline mode, any name) or BOTH. [region]: IN, GLOBAL. */
data class DirServer(val name: String, val address: String, val region: String, val mode: String, val tags: String, val about: String)

data class LiveStatus(val online: Boolean, val players: Int, val max: Int, val version: String, val motd: String, val icon: String?)

object ServerDirectory {
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
    /** Anyone can extend this list without a launcher update: edit servers.json in the Blanc-Web repo. */
    private const val REMOTE = "https://raw.githubusercontent.com/anjalifredy-ai/Blanc-Web/feature/initial-site/public/servers.json"

    val bundled = listOf(
        DirServer("Hypixel", "mc.hypixel.net", "GLOBAL", "PREMIUM", "Minigames, SkyBlock, Bed Wars", "The biggest Minecraft network."),
        DirServer("CubeCraft", "play.cubecraft.net", "GLOBAL", "PREMIUM", "Minigames, Eggwars", "Popular minigame network."),
        DirServer("Wynncraft", "play.wynncraft.com", "GLOBAL", "PREMIUM", "MMORPG", "Huge RPG world inside Minecraft."),
        DirServer("Minehut", "mc.minehut.com", "GLOBAL", "BOTH", "Free hosted servers lobby", "Lobby for thousands of community servers."),
        DirServer("FireMC", "play.firemc.fun", "IN", "BOTH", "Lifesteal, PvP, Survival", "Large Indian Java + Bedrock server."),
        DirServer("DG Network", "play.dgnetwork.in", "IN", "BOTH", "Java + Bedrock", "Indian network for Java and Bedrock."),
        DirServer("ND Network", "play.ndnetwork.in:7277", "IN", "BOTH", "OneBlock, Skyblock", "Indian server with events."),
        DirServer("Indian MC", "indianmc.in", "IN", "BOTH", "Survival", "Indian community server."),
        DirServer("AcentraMC", "play.acentramc.com", "IN", "CRACKED", "Lifesteal, Practice, PvP", "Cracked, no premium account needed."),
        DirServer("AquaMC", "play.aquamc.in", "IN", "CRACKED", "Lifesteal, Practice, BoxPvP", "Indian cracked practice and lifesteal."),
        DirServer("Pookie SMP", "khushigaming.com:1241", "IN", "CRACKED", "Lifesteal, Survival", "Offline mode survival, crossplay."),
        DirServer("Ice SMP", "play.icesmp.xyz", "IN", "CRACKED", "Survival, PvP, Economy", "Cracked + crossplay."),
        DirServer("WaterMC", "play.watermc.in:25566", "IN", "BOTH", "KitPvP", "Indian KitPvP server."),
        DirServer("CherryCraft", "cherrycraft.fun", "IN", "CRACKED", "Survival", "Cracked server for everyone."),
        DirServer("BlenderMC", "play.blendermc.fun", "IN", "BOTH", "Survival", "Indian community server."),
        DirServer("NokiaMC", "play.nokiamc.fun", "IN", "BOTH", "Kits, Keyalls", "Free ranks and kits."),
        DirServer("CloudFall SMP", "mc.playstorm.cloud", "IN", "BOTH", "Vanilla-like survival", "Paper survival with Bedrock support."),
        DirServer("AtlantisMC", "atlantismc.softhost.pro:25572", "IN", "CRACKED", "Lifesteal", "Java, cracked Java and Pojav supported.")
    )

    fun fromJson(json: String): List<DirServer> {
        val arr: JSONArray = JSONObject(json).getJSONArray("servers")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val addr = o.optString("address"); if (ServerAddress.parse(addr) == null) return@mapNotNull null
            DirServer(o.optString("name").take(60).ifBlank { addr }, addr, o.optString("region", "GLOBAL").uppercase(),
                o.optString("mode", "BOTH").uppercase(), o.optString("tags").take(80), o.optString("about").take(160))
        }
    }

    /** Bundled list plus whatever the website's servers.json adds (duplicates by address are dropped). */
    fun load(): List<DirServer> {
        val remote = runCatching {
            http.newCall(Request.Builder().url(REMOTE).build()).execute().use { if (it.isSuccessful) fromJson(it.body!!.string()) else emptyList() }
        }.getOrDefault(emptyList())
        return (remote + bundled).distinctBy { it.address.lowercase() }
    }

    fun status(address: String): LiveStatus? = runCatching {
        http.newCall(Request.Builder().url("https://api.mcstatus.io/v2/status/java/" + java.net.URLEncoder.encode(address, "UTF-8")).build()).execute().use { r ->
            if (!r.isSuccessful) return@use null
            val o = JSONObject(r.body!!.string())
            val p = o.optJSONObject("players")
            LiveStatus(o.optBoolean("online"), p?.optInt("online") ?: 0, p?.optInt("max") ?: 0,
                o.optJSONObject("version")?.optString("name_clean").orEmpty(), o.optJSONObject("motd")?.optString("clean").orEmpty().lineSequence().firstOrNull().orEmpty(),
                o.optString("icon").ifBlank { null })
        }
    }.getOrNull()
}
