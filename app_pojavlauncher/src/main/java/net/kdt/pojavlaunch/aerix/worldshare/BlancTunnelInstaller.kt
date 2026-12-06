package net.kdt.pojavlaunch.aerix.worldshare

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * Puts Blanc's own tunnel plugin (the `:blanc_tunnel` module, bundled in the APK) into a Paper server's
 * `plugins/` folder. The plugin gets a public e4mc-relay address for the server. Only the file this object
 * owns (`plugins/BlancTunnel.jar`) is ever written.
 */
object BlancTunnelInstaller {
    private const val ASSET = "components/blanc_tunnel/blanc_tunnel.jar"
    private const val TARGET = "BlancTunnel.jar"
    private val addrRe = Regex("\\[BlancTunnel] address: (\\S+)")

    fun installedIn(serverDir: File): Boolean = File(serverDir, "plugins/$TARGET").isFile

    /** The tunnel library needs Java 11, so Minecraft versions older than 1.17 are out. */
    private fun supported(mcVersion: String): Boolean {
        val parts = mcVersion.split('.')
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: return true // new-style versions like 26.3
        return parts[0] != "1" || minor >= 17
    }

    fun install(context: Context, serverDir: File, mcVersion: String) {
        if (!supported(mcVersion)) throw IOException("Needs Minecraft 1.17 or newer")
        val bytes = context.assets.open(ASSET).use { it.readBytes() }
        if (bytes.isEmpty()) throw IOException("Tunnel is missing from this build")
        val dir = File(serverDir, "plugins").apply { mkdirs() }
        val tmp = File(dir, "$TARGET.tmp")
        tmp.writeBytes(bytes)
        val target = File(dir, TARGET)
        if (!tmp.renameTo(target)) { tmp.delete(); throw IOException("Could not write the plugin file") }
    }

    /** Newest address the tunnel printed to the console, or null. */
    fun address(console: String): String? {
        var a: String? = null
        console.lineSequence().forEach { l -> addrRe.find(l)?.let { a = it.groupValues[1] } }
        return a
    }
}
