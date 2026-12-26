package net.kdt.pojavlaunch.aerix.hosting

import android.content.Context
import java.io.File

/**
 * Keeps a world online after the player has left it.
 *
 * While a world is open to LAN, [LanTunnelWatcher] calls [markOpen]. When the game is over and the
 * launcher is on screen again, [handoffIfPending] copies the newest save into a hosted server that
 * runs 24/7 on the same tunnel port, so friends keep playing. At the next game launch [pullBack]
 * stops that server and copies the world back first, so the player never opens an old copy.
 */
object LanHandoff {
    private const val P = "blanc_lan"
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(P, Context.MODE_PRIVATE)

    fun markOpen(c: Context, dir: File, versionId: String?) {
        prefs(c).edit().putString("openDir", dir.absolutePath).putString("openVersion", versionId ?: "").apply()
    }

    fun rememberPublicPort(c: Context, port: Int) { prefs(c).edit().putInt("publicPort", port).apply() }

    private fun newestSave(dir: File): File? =
        File(dir, "saves").listFiles()?.filter { it.isDirectory && File(it, "level.dat").exists() && !it.name.endsWith("_blanc_backup") }
            ?.maxByOrNull { File(it, "level.dat").lastModified() }

    /** Called when the launcher screen is shown: a world was open when the game ended, so keep it online. */
    fun handoffIfPending(c: Context) {
        val p = prefs(c)
        if (p.getString("hsId", null) != null) return          // already hosted
        val dir = p.getString("openDir", null)?.let { File(it) } ?: return
        LanTunnelWatcher.loadPref(c)
        LanTunnelWatcher.closeTunnel()
        File(dir, "config/blanc_lan_port.txt").delete()
        File(dir, "config/blanc_lan_address.txt").delete()
        if (!LanTunnelWatcher.enabled) { p.edit().remove("openDir").apply(); return }
        val version = p.getString("openVersion", "").orEmpty()
        val port = p.getInt("publicPort", 0)
        p.edit().remove("openDir").apply()
        val save = newestSave(dir) ?: return
        // The server now owns this world. Do not let the game open a second, older copy to LAN.
        LanTunnelWatcher.setAuto(dir, false)
        val mc = net.kdt.pojavlaunch.aerix.bridge.GameDownloadTarget.minecraftVersionIn(version) ?: version
        if (mc.isBlank()) return
        fun say(t: String) = android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(c.applicationContext, t, android.widget.Toast.LENGTH_LONG).show()
        }
        Thread({
            runCatching {
                // Let the world finish saving after the player left it before it is copied.
                Thread.sleep(6000)
                say("Keeping your world online: preparing the server (1-3 min)...")
                val store = HostClient.store(c)
                val software = if (runCatching { ServerCatalog.versions(ServerSoftware.PAPER) }.getOrNull()?.contains(mc) == true) ServerSoftware.PAPER else ServerSoftware.VANILLA
                val sv = store.create(save.name, software, mc, true)
                sv.autoSleep = false          // 24/7
                sv.tunnelEnabled = true
                sv.onlineMode = false         // friends on offline launchers can join too
                if (port > 0) sv.publicPort = port
                store.save(sv)
                if (port > 0) File(store.dir(sv.id), "tunnel-port.txt").writeText(port.toString())
                p.edit().putString("hsId", sv.id).putString("hsDir", dir.absolutePath).putString("hsSave", save.name).apply()
                HostClient.install(c, sv.id)
                // Wait for the download to finish, then put the world in place and start.
                val deadline = System.currentTimeMillis() + 15 * 60_000
                while (System.currentTimeMillis() < deadline) {
                    Thread.sleep(2000)
                    if (store.get(sv.id)?.installed == true) break
                }
                if (store.get(sv.id)?.installed != true) { say("Server download did not finish (check internet)."); return@runCatching }
                val dest = File(store.dir(sv.id), "world")
                dest.deleteRecursively()
                save.copyRecursively(dest, overwrite = true)
                HostClient.startNow(c, sv.id)
                say("World server started. Friends can keep joining the same address.")
                keepRoomCode(c, sv.id, File(dest, "blanc_room.json"))
            }.onFailure { say("Could not keep the world online: ${it.javaClass.simpleName} ${it.message.orEmpty().take(80)}") }
        }, "Blanc-Lan-Handoff").start()
    }

    private val roomCode = Regex("\"code\"\\s*:\\s*\"([A-Z0-9]{5})\"")
    private val roomToken = Regex("\"token\"\\s*:\\s*\"([^\"]+)\"")

    /**
     * The in-game mod gives every world a 5-letter room code. While the hosted server runs, keep that code
     * pointing at the server's newest tunnel address, so friends can still type the same code after the player left.
     */
    private fun keepRoomCode(c: Context, id: String, file: File) {
        val text = runCatching { file.readText() }.getOrNull() ?: return
        val code = roomCode.find(text)?.groupValues?.get(1) ?: return
        val token = roomToken.find(text)?.groupValues?.get(1) ?: return
        Thread({
            var last = ""
            var sinceBeat = 0
            while (prefs(c).getString("hsId", null) == id) {
                runCatching {
                    val raw = HostClient.consoleTail(c, id, 64 * 1024)
                    val addr = net.kdt.pojavlaunch.aerix.worldshare.BlancTunnelInstaller.address(raw)
                    if (addr != null && (addr != last || sinceBeat >= 20)) {
                        if (net.kdt.pojavlaunch.aerix.cloud.BlancCloud.publishWith(code, token, addr) != null) { last = addr; sinceBeat = 0 }
                    }
                }
                sinceBeat++
                Thread.sleep(3000)
            }
        }, "Blanc-Room-Keeper").apply { isDaemon = true }.start()
    }

    /** Called right before the game starts: take the world back from the hosted server. */
    fun pullBack(c: Context, dir: File) {
        val p = prefs(c)
        val id = p.getString("hsId", null) ?: return
        if (p.getString("hsDir", null) != dir.absolutePath) return
        val save = p.getString("hsSave", null) ?: return
        runCatching {
            val store = HostClient.store(c)
            HostClient.stopServer(c, id)
            val deadline = System.currentTimeMillis() + 40_000
            Thread.sleep(1500)
            while (System.currentTimeMillis() < deadline) {
                val st = HostClient.status(c)
                if (st.serverId != id || st.state == HostStatus.OFF || st.state == HostStatus.SLEEPING || st.state == HostStatus.ERROR) break
                Thread.sleep(1000)
            }
            HostClient.stopHosting(c, id)
            val from = File(store.dir(id), "world")
            if (File(from, "level.dat").exists()) {
                val target = File(dir, "saves/$save")
                val backup = File(dir, "saves/${save}_blanc_backup")
                if (target.exists()) { backup.deleteRecursively(); target.renameTo(backup) }
                from.copyRecursively(target, overwrite = true)
            }
            runCatching { store.delete(id) }
        }
        p.edit().remove("hsId").remove("hsDir").remove("hsSave").apply()
    }
}
