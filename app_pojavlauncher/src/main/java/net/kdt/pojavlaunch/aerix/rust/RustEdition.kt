package net.kdt.pojavlaunch.aerix.rust

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * "Rust Edition": Starling (github.com/JuanLuci/starling), the Rust rewrite of Minecraft Java for Android.
 * It is a separate app with its own touch controls. Blanc downloads its official release APK, helps install
 * it, and opens it. Starling sets up its game files itself the first time it starts.
 */
object RustEdition {
    private const val API = "https://api.github.com/repos/JuanLuci/starling/releases/latest"

    var status by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set

    /** The installed Starling app's launch intent, found by its label so the package name is not needed. */
    fun launchIntent(c: Context): Intent? {
        val pm = c.packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val hit = pm.queryIntentActivities(q, 0).firstOrNull {
            it.loadLabel(pm).toString().contains("starling", ignoreCase = true) && it.activityInfo.packageName != c.packageName
        } ?: return null
        return pm.getLaunchIntentForPackage(hit.activityInfo.packageName)
    }

    fun isInstalled(c: Context) = runCatching { launchIntent(c) != null }.getOrDefault(false)

    /** Opens Starling if it is installed, otherwise downloads and installs it. */
    private const val ENGINE_ACTIVITY = "io.github.juanluci.starling.LauncherActivity"

    /** True when this build of Blanc carries the Starling engine itself (built into the APK by CI). */
    fun bundled(): Boolean = runCatching { Class.forName(ENGINE_ACTIVITY); true }.getOrDefault(false) &&
        Build.VERSION.SDK_INT >= 26 && Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")

    fun open(c: Context) {
        if (bundled()) {
            runCatching { c.startActivity(Intent().setClassName(c.packageName, ENGINE_ACTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { status = "Could not start Rust Edition: ${it.message}" }
            return
        }
        val intent = runCatching { launchIntent(c) }.getOrNull()
        if (intent != null) { c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return }
        downloadAndInstall(c.applicationContext)
    }

    private fun post(block: () -> Unit) = android.os.Handler(android.os.Looper.getMainLooper()).post(block)

    private fun downloadAndInstall(c: Context) {
        if (busy) return
        busy = true; status = "Finding Starling..."
        Thread({
            try {
                val meta = JSONObject(String(open(API).inputStream.use { it.readBytes() }))
                val assets = meta.getJSONArray("assets")
                val abis = Build.SUPPORTED_ABIS.toList()
                var url: String? = null
                outer@ for (abi in abis) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.getString("name").endsWith(".apk") && a.getString("name").contains(abi)) { url = a.getString("browser_download_url"); break@outer }
                }
                val link = url ?: throw IllegalStateException("No Starling APK for this phone")
                require(link.startsWith("https://github.com/JuanLuci/starling/")) { "Unexpected download address" }
                val dir = File(c.cacheDir, "updates").apply { mkdirs() }
                val file = File(dir, "starling.apk")
                val con = open(link)
                val total = con.contentLengthLong
                var done = 0L
                con.inputStream.use { i -> file.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024); var n: Int; var last = 0L
                    while (i.read(buf).also { n = it } != -1) {
                        o.write(buf, 0, n); done += n
                        val now = System.currentTimeMillis()
                        if (now - last > 400) { last = now; val s = if (total > 0) "Downloading Starling ${done * 100 / total}%" else "Downloading Starling..."; post { status = s } }
                    }
                } }
                post {
                    busy = false; status = "Downloaded. Install it, then tap Rust Edition again."
                    if (Build.VERSION.SDK_INT >= 26 && !c.packageManager.canRequestPackageInstalls()) {
                        c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        status = "Allow Blanc to install apps, then tap Rust Edition again."
                    } else {
                        val uri = FileProvider.getUriForFile(c, "${c.packageName}.updates", file)
                        c.startActivity(Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            clipData = ClipData.newRawUri("Starling", uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    }
                }
            } catch (e: Throwable) {
                post { busy = false; status = "Could not get Starling: ${e.message ?: e.javaClass.simpleName}" }
            }
        }, "Blanc-Rust-Edition").start()
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10000; readTimeout = 20000; instanceFollowRedirects = true
        setRequestProperty("User-Agent", "BlancLauncher/1.0"); setRequestProperty("Accept", "application/octet-stream, application/json")
    }
}
