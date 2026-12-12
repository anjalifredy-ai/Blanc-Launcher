package net.kdt.pojavlaunch.aerix.hosting

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * Pairs with the in-game bridge mod: the mod opens every single-player world to LAN and writes the
 * port to `config/blanc_lan_port.txt`; this puts a public tunnel in front of that port and writes the
 * address back to `config/blanc_lan_address.txt`. The tunnel is closed when the world is left.
 */
object LanTunnelWatcher {
    /** Public address of the world that is open right now, or empty. */
    var address by mutableStateOf("")
        private set
    var status by mutableStateOf("")
        private set

    @Volatile private var started = false
    @Volatile private var gameDir: File? = null
    @Volatile private var version: String? = null
    private var tunnel: BoreTunnel? = null
    private var tunnelPort = 0

    /** Turns the automatic LAN host on or off for an instance (the mod re-reads it for each world). */
    fun setAuto(dir: File, enabled: Boolean) {
        runCatching {
            File(dir, "config").mkdirs()
            File(dir, "config/blanc_lan.properties").writeText("auto=$enabled\n")
        }
    }

    /** The master switch shown in the Hosting page. On by default. */
    var enabled by mutableStateOf(true)
        private set

    fun loadPref(context: Context) {
        enabled = context.applicationContext.getSharedPreferences("blanc_lan", Context.MODE_PRIVATE).getBoolean("enabled", true)
    }

    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        context.applicationContext.getSharedPreferences("blanc_lan", Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
        gameDir?.let { setAuto(it, on) }
    }

    @Synchronized
    fun start(context: Context, dir: File, versionId: String? = null) {
        gameDir = dir
        version = versionId
        LanHandoff.pullBack(context, dir)
        loadPref(context)
        setAuto(dir, enabled)
        if (started) return
        started = true
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        Thread({
            while (true) {
                try {
                    Thread.sleep(1000)
                    poll(app, main)
                } catch (_: InterruptedException) {
                    return@Thread
                } catch (_: Throwable) {
                }
            }
        }, "Blanc-Lan-Watcher").apply { isDaemon = true }.start()
    }

    /** Drops the LAN tunnel without waiting for the port file to go away (the game is over). */
    @Synchronized
    fun closeTunnel() {
        tunnel?.stop(); tunnel = null; tunnelPort = 0
        Handler(Looper.getMainLooper()).post { address = ""; status = "" }
    }

    private fun poll(app: Context, main: Handler) {
        val dir = gameDir ?: return
        val port = runCatching { File(dir, "config/blanc_lan_port.txt").readText().trim().toInt() }.getOrDefault(0)
        if (port <= 0) {
            if (tunnel != null) {
                tunnel?.stop(); tunnel = null; tunnelPort = 0
                main.post { address = ""; status = "" }
                // The world was left while the game is still running: keep it online right away.
                LanHandoff.handoffIfPending(app)
            }
            return
        }
        LanHandoff.markOpen(app, dir, version)
        if (port == tunnelPort && tunnel != null) return
        tunnel?.stop()
        tunnelPort = port
        main.post { status = "Opening tunnel..."; address = "" }
        tunnel = BoreTunnel(BoreTunnel.DEFAULT_RELAY, port, 0, object : BoreTunnel.Listener {
            override fun onState(state: String) { main.post { if (address.isEmpty()) status = state } }
            override fun onPublicPort(publicPort: Int) {
                LanHandoff.rememberPublicPort(app, publicPort)
                val addr = "${BoreTunnel.DEFAULT_RELAY}:$publicPort"
                runCatching { File(dir, "config/blanc_lan_address.txt").writeText(addr) }
                main.post {
                    address = addr; status = "Online"
                    runCatching {
                        (app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("Blanc world address", addr))
                    }
                    Toast.makeText(app, "World is online: $addr (copied)", Toast.LENGTH_LONG).show()
                }
            }
        }).also { it.start() }
    }
}
