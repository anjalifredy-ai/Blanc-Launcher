package net.kdt.pojavlaunch.aerix.hosting

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom

/**
 * Lets the Blanc website control the servers hosted on this phone (create, start, stop, console, settings).
 * Off until the player switches it on. The phone polls a small command queue in Blanc Cloud
 * (see supabase/blanc_remote.sql); the long random key is the only credential and lives only here and in the link.
 */
object RemotePanel {
    private const val URL_BASE = "https://xsqdjnbjzlcxzbgruutt.supabase.co"
    private const val KEY = "sb_publishable_UXFNH-BRJeojOlm4ZWTb3g_x_EE2EAc"
    const val SITE = "https://blancstudios.vercel.app/#/panel/"

    @Volatile private var running = false
    @Volatile var lastError: String = ""
        private set
    @Volatile var online: Boolean = false
        private set
    private var watch = ""
    private val versions = HashMap<String, List<String>>()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("blanc_remote", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("on", false)
    fun setEnabled(c: Context, on: Boolean) { prefs(c).edit().putBoolean("on", on).apply(); if (on) start(c) }

    fun key(c: Context): String {
        val p = prefs(c)
        return p.getString("key", null) ?: run {
            val a = "abcdefghijklmnopqrstuvwxyz0123456789"
            val r = SecureRandom()
            val k = (1..28).map { a[r.nextInt(a.length)] }.joinToString("")
            p.edit().putString("key", k).apply(); k
        }
    }

    /** Makes a new key: the old link stops working. */
    fun resetKey(c: Context) { prefs(c).edit().remove("key").apply() }

    fun link(c: Context) = SITE + key(c)

    @Synchronized
    fun start(c: Context) {
        if (running) return
        running = true
        val app = c.applicationContext
        Thread({
            var active = false
            while (true) {
                try {
                    if (!enabled(app)) { online = false; Thread.sleep(3000); continue }
                    active = tick(app)
                    online = true
                    lastError = ""
                } catch (_: InterruptedException) {
                    return@Thread
                } catch (t: Throwable) {
                    online = false
                    lastError = t.message.orEmpty().take(80)
                }
                try { Thread.sleep(if (active) 2500L else 12000L) } catch (_: InterruptedException) { return@Thread }
            }
        }, "Blanc-Remote-Panel").apply { isDaemon = true }.start()
    }

    private fun rpc(fn: String, body: JSONObject): String {
        val c = URL("$URL_BASE/rest/v1/rpc/$fn").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 6000; c.readTimeout = 10000; c.doOutput = true
        c.setRequestProperty("apikey", KEY); c.setRequestProperty("Authorization", "Bearer $KEY")
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        if (c.responseCode !in 200..299) throw java.io.IOException("cloud ${c.responseCode}")
        return c.inputStream.bufferedReader().readText().trim()
    }

    private fun tick(c: Context): Boolean {
        val store = HostClient.store(c)
        val status = HostClient.status(c)
        val servers = JSONArray()
        for (s in store.list()) {
            servers.put(JSONObject()
                .put("id", s.id).put("name", s.name).put("description", s.description)
                .put("software", s.software.name).put("mcVersion", s.mcVersion)
                .put("onlineMode", s.onlineMode).put("maxPlayers", s.maxPlayers).put("ramMb", s.ramMb)
                .put("gamemode", s.gamemode).put("difficulty", s.difficulty).put("pvp", s.pvp)
                .put("whitelist", s.whitelist).put("allowFlight", s.allowFlight).put("commandBlocks", s.commandBlocks)
                .put("viewDistance", s.viewDistance).put("seed", s.seed).put("autoSleep", s.autoSleep)
                .put("tunnelEnabled", s.tunnelEnabled).put("performancePreset", s.performancePreset)
                .put("installed", s.installed))
        }
        val watchId = watch.ifBlank { status.serverId }
        val console = if (watchId.isNotBlank()) runCatching { HostClient.consoleTail(c, watchId, 24 * 1024) }.getOrDefault("") else ""
        val e4 = net.kdt.pojavlaunch.aerix.worldshare.BlancTunnelInstaller.address(console)
        val vj = JSONObject()
        for ((k, v) in versions) vj.put(k, JSONArray(v))
        val sw = JSONArray(ServerSoftware.values().map { JSONObject().put("id", it.name).put("label", it.displayName).put("modded", it.needsInstaller) })
        val state = JSONObject()
            .put("servers", servers).put("versions", vj).put("softwares", sw)
            .put("status", JSONObject().put("serverId", status.serverId).put("state", status.state).put("message", status.message)
                .put("players", status.players).put("maxPlayers", status.maxPlayers).put("publicAddress", status.publicAddress))
            .put("e4", e4 ?: "")
        val reply = JSONObject(rpc("blanc_dev_push", JSONObject().put("p_key", key(c)).put("p_state", state).put("p_console", console)))
        watch = reply.optString("watch", "")
        val active = reply.optBoolean("active", false)
        val cmds = JSONArray(rpc("blanc_dev_pull", JSONObject().put("p_key", key(c))))
        for (i in 0 until cmds.length()) runCatching { run(c, cmds.getJSONObject(i)) }
        return active || cmds.length() > 0
    }

    private fun apply(s: HostedServer, o: JSONObject) {
        o.optString("name").takeIf { it.isNotBlank() && o.has("name") }?.let { s.name = it.take(40) }
        if (o.has("description")) s.description = o.optString("description").take(120)
        if (o.has("onlineMode")) s.onlineMode = o.optBoolean("onlineMode")
        if (o.has("maxPlayers")) s.maxPlayers = o.optInt("maxPlayers").coerceIn(1, 200)
        if (o.has("ramMb")) s.ramMb = o.optInt("ramMb").coerceIn(512, 6144)
        if (o.has("gamemode")) o.optString("gamemode").takeIf { it in setOf("survival", "creative", "adventure", "spectator") }?.let { s.gamemode = it }
        if (o.has("difficulty")) o.optString("difficulty").takeIf { it in setOf("peaceful", "easy", "normal", "hard") }?.let { s.difficulty = it }
        if (o.has("pvp")) s.pvp = o.optBoolean("pvp")
        if (o.has("whitelist")) s.whitelist = o.optBoolean("whitelist")
        if (o.has("allowFlight")) s.allowFlight = o.optBoolean("allowFlight")
        if (o.has("commandBlocks")) s.commandBlocks = o.optBoolean("commandBlocks")
        if (o.has("viewDistance")) s.viewDistance = o.optInt("viewDistance").coerceIn(2, 16)
        if (o.has("seed")) s.seed = o.optString("seed").take(40)
        if (o.has("autoSleep")) s.autoSleep = o.optBoolean("autoSleep")
        if (o.has("tunnelEnabled")) s.tunnelEnabled = o.optBoolean("tunnelEnabled")
        if (o.has("performancePreset")) s.performancePreset = o.optBoolean("performancePreset")
    }

    private fun run(c: Context, cmd: JSONObject) {
        val store = HostClient.store(c)
        val id = cmd.optString("id")
        when (cmd.optString("t")) {
            "create" -> {
                val sw = ServerSoftware.valueOf(cmd.getString("software"))
                val mc = cmd.getString("mcVersion")
                val sv = store.create(cmd.optString("name", "My Server"), sw, mc, true)
                apply(sv, cmd)
                store.save(sv)
                HostClient.install(c, sv.id)
                watch = sv.id
                if (!sw.needsInstaller) Thread({
                    val end = System.currentTimeMillis() + 15 * 60_000
                    while (System.currentTimeMillis() < end) {
                        Thread.sleep(3000)
                        if (store.get(sv.id)?.installed == true) {
                            runCatching { net.kdt.pojavlaunch.aerix.worldshare.BlancTunnelInstaller.install(c, store.dir(sv.id), mc) }
                            break
                        }
                    }
                }, "Blanc-Remote-Tunnel").start()
            }
            "start" -> HostClient.startNow(c, id)
            "stop" -> HostClient.stopServer(c, id)
            "delete" -> { HostClient.stopServer(c, id); Thread.sleep(2000); runCatching { HostClient.stopHosting(c, id) }; store.delete(id) }
            "command" -> cmd.optString("text").take(200).takeIf { it.isNotBlank() }?.let { HostClient.command(c, id, it.removePrefix("/")) }
            "settings" -> store.get(id)?.let { s -> apply(s, cmd.getJSONObject("s")); store.save(s) }
            "versions" -> {
                val sw = ServerSoftware.valueOf(cmd.getString("software"))
                if (!versions.containsKey(sw.name)) versions[sw.name] = ServerCatalog.versions(sw).take(60)
            }
            "logo" -> store.saveLogo(id, Base64.decode(cmd.getString("png"), Base64.DEFAULT))
        }
    }
}
