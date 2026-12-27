package net.kdt.pojavlaunch.aerix.worldshare

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** Installs the VoxelPort mod (India relay) and keeps a DuckDNS name pointed at that relay. */
object VoxelPortTunnel {
    private const val MOD_URL = "https://github.com/VOXELPORT/VoxelPort/releases/download/v1.5.0/VoxelPort-1.5.0.jar"
    private const val MOD_NAME = "VoxelPort-1.5.0.jar"
    private const val MOD_SHA256 = "01318c455496def9c706424e81d539e4fc10e591fdeafd3a9cf64d7c9b384fc8"
    private const val PREFS = "blanc_voxelport"
    const val DEFAULT_HOST = "play.voxelport.in"

    /** Returns true only when the jar was added now. Blocking; call off the main thread. */
    fun install(gameDir: File, mcVersion: String): Boolean {
        if (!VoxelPortPolicy.supports(mcVersion)) return false
        val mods = File(gameDir, "mods")
        if (!mods.isDirectory && !mods.mkdirs()) throw IOException("Cannot create the mods folder.")
        if (mods.listFiles()?.any { it.name.startsWith("voxelport", ignoreCase = true) } == true) return false
        val temp = File.createTempFile(".voxelport-", ".part", mods)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val connection = URL(MOD_URL).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > 5_000_000) throw IOException("VoxelPort download is too large.")
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            if (actual != MOD_SHA256) throw IOException("VoxelPort checksum did not match; nothing was installed.")
            if (!temp.renameTo(File(mods, MOD_NAME))) throw IOException("Could not install VoxelPort.")
            return true
        } finally {
            temp.delete()
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun subdomain(context: Context): String = prefs(context).getString("sub", "").orEmpty()
    fun token(context: Context): String = prefs(context).getString("token", "").orEmpty()
    fun lastAddress(context: Context): String = prefs(context).getString("address", "").orEmpty()
    fun rememberAddress(context: Context, address: String) = prefs(context).edit().putString("address", address).apply()
    fun save(context: Context, sub: String, token: String) =
        prefs(context).edit().putString("sub", sub).putString("token", token).apply()

    /** Points sub.duckdns.org at the relay's IPv4 address. Blocking. The token is never logged. */
    fun updateDns(sub: String, token: String, relayHost: String) {
        val ip = InetAddress.getAllByName(relayHost).firstOrNull { it is Inet4Address }?.hostAddress
            ?: throw IOException("Could not look up the relay address.")
        val answer = try {
            val url = "https://www.duckdns.org/update?domains=" + URLEncoder.encode(sub, "UTF-8") +
                "&token=" + URLEncoder.encode(token, "UTF-8") + "&ip=" + ip
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.inputStream.bufferedReader().use { it.readText().trim() }
        } catch (e: IOException) {
            // The original message would carry the request URL, and with it the token.
            throw IOException("Could not reach DuckDNS. Check your internet.")
        }
        if (answer != "OK") throw IOException("DuckDNS rejected it. Check the subdomain and token.")
    }

    /** name.duckdns.org:port for a relay address, or null until both are known. */
    fun customAddress(sub: String, relayAddress: String): String? =
        if (sub.isEmpty() || !relayAddress.contains(':')) null
        else "$sub.duckdns.org:${relayAddress.substringAfterLast(':')}"
}
