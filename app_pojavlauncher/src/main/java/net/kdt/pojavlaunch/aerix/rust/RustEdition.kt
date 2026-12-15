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

    /**
     * Gives Starling the player Blanc is signed in as, so there is no second sign-in. Blanc's own
     * account becomes Starling's selected offline profile (a Microsoft token cannot be handed over).
     */
    fun syncAccount(c: Context) {
        runCatching {
            val name = net.kdt.pojavlaunch.aerix.bridge.PojavAccountBridge.current?.username.orEmpty().trim()
            if (!Regex("[A-Za-z0-9_]{1,16}").matches(name)) return
            val dir = File(c.filesDir, "accounts").apply { mkdirs() }
            val file = File(dir, "accounts.json")
            val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: JSONObject()
            if (!json.has("accounts")) json.put("accounts", org.json.JSONArray())
            val offline = json.optJSONArray("offline") ?: org.json.JSONArray()
            if ((0 until offline.length()).none { offline.getString(it) == name }) offline.put(name)
            json.put("offline", offline)
            json.put("offline_selected", name)
            json.put("selected", JSONObject.NULL)
            file.writeText(json.toString())
        }
    }

    /** Starling's game folder: shared storage when it has one, else the app's own files. */
    fun gameFolder(c: Context): File {
        val shared = File(android.os.Environment.getExternalStorageDirectory(), "Starling")
        val ok = Build.VERSION.SDK_INT >= 30 && android.os.Environment.isExternalStorageManager() && shared.isDirectory
        return if (ok) shared else c.filesDir
    }

    private fun toast(c: Context, m: String) = post { android.widget.Toast.makeText(c, m, android.widget.Toast.LENGTH_LONG).show() }

    /** Puts a Modrinth/CurseForge file where Rust Edition reads it. Only what Horizon can really use. */
    fun installAsset(c: Context, type: net.kdt.pojavlaunch.aerix.bridge.AssetType, file: net.kdt.pojavlaunch.aerix.bridge.AssetFile) {
        val app = c.applicationContext
        val sub = when (type) {
            net.kdt.pojavlaunch.aerix.bridge.AssetType.RESOURCE_PACK -> "resourcepacks"
            net.kdt.pojavlaunch.aerix.bridge.AssetType.SHADER_PACK -> {
                if (!file.fileName.endsWith(".hshader")) { toast(app, "Rust me sirf .hshader shaders chalte hain (Modrinth/OptiFine shaders nahi). Rust ke andar Mods > Shaders se lo."); return }
                "shaderpacks"
            }
            net.kdt.pojavlaunch.aerix.bridge.AssetType.MOD -> {
                if (file.fileName.endsWith(".hmod")) "horizon-mods"
                else if (file.fileName.endsWith(".hnmod")) "horizon-mods"
                else { toast(app, "Java .jar mod Rust me nahi chalta. Rust ke andar apna mod browser hai jo Java mod ka data port karta hai."); return }
            }
            else -> { toast(app, "Ye type Rust Edition ke liye nahi hai"); return }
        }
        val url = file.url
        if (url == null || !url.startsWith("https://cdn.modrinth.com/") && !url.startsWith("https://edge.forgecdn.net/") && !url.startsWith("https://mediafilez.forgecdn.net/")) {
            toast(app, "Download address safe nahi hai"); return
        }
        toast(app, "Rust ke liye download ho raha hai: ${file.fileName}")
        Thread({
            try {
                val dir = File(gameFolder(app), sub).apply { mkdirs() }
                val out = File(dir, file.fileName.replace(Regex("[^A-Za-z0-9._ -]"), "_"))
                val con = open(url)
                con.inputStream.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                toast(app, "Rust Edition me install ho gaya: ${out.name}")
            } catch (e: Exception) {
                toast(app, "Download fail: ${e.message}")
            }
        }, "rust-asset").start()
    }

    fun open(c: Context) {
        if (bundled()) {
            syncAccount(c)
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
