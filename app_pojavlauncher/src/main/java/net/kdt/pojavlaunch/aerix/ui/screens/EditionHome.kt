package net.kdt.pojavlaunch.aerix.ui.screens

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import net.kdt.pojavlaunch.aerix.bedrock.BedrockDetector
import net.kdt.pojavlaunch.aerix.bedrock.BedrockInstaller
import net.kdt.pojavlaunch.aerix.bedrock.BedrockVersions
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyColumn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.aerix.theme.AerixSurface
import net.kdt.pojavlaunch.aerix.ui.LauncherSection

enum class Edition(val label: String) { JAVA("Java Edition"), BEDROCK("Bedrock Edition") }

/** The chosen edition, remembered between launches. */
object EditionState {
    private const val PREFS = "aerix_edition"
    var current by mutableStateOf(Edition.JAVA)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("edition", "JAVA")
        }.getOrNull()
        current = if (saved == "BEDROCK") Edition.BEDROCK else Edition.JAVA
    }

    fun set(context: Context, edition: Edition) {
        current = edition
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("edition", edition.name).apply() }
    }
}

/** Home with a Java / Bedrock switch on top. Bedrock opens only when the player's own Play Store copy is installed. */
@Composable
fun EditionHome(activity: FragmentActivity, navigate: (LauncherSection) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { EditionState.load(context) }
    var detection by remember { mutableStateOf(BedrockDetector.detect(context)) }
    var menu by remember { mutableStateOf(false) }
    val edition = EditionState.current
    var hasSaved by remember { mutableStateOf(false) }
    LaunchedEffect(edition, detection.versionCode, detection.installed) { hasSaved = withContext(Dispatchers.IO) { BedrockVersions.list(context).isNotEmpty() } }
    // Re-check when the screen is shown again, e.g. after installing Minecraft from Google Play.
    LaunchedEffect(edition) { detection = BedrockDetector.detect(context) }
    // Every Play Store version this launcher sees is kept automatically; no button needed.
    LaunchedEffect(detection.versionCode) { withContext(Dispatchers.IO) { BedrockVersions.autoSave(context) } }
    // A copy that was removed while Bedrock is selected sends the user back to Java.
    LaunchedEffect(detection.installed, detection.fromPlayStore, hasSaved) {
        if (edition == Edition.BEDROCK && !detection.allowed() && !hasSaved) EditionState.set(context, Edition.JAVA)
    }

    val switcher: @Composable () -> Unit = {
            Box {
                Row(
                    Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).background(androidx.compose.ui.graphics.Color(0x66140E27))
                        .border(androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0x558B5CF6)), androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .clickable { detection = BedrockDetector.detect(context); menu = true }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(edition.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = androidx.compose.ui.graphics.Color(0xFFF4F0FF))
                    Spacer(Modifier.width(6.dp))
                    Text("\u2304", fontSize = 13.sp, color = androidx.compose.ui.graphics.Color(0xFFA79DC4))
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Java Edition") }, onClick = { EditionState.set(context, Edition.JAVA); menu = false })
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text("Bedrock Edition")
                                if (!detection.allowed()) Text(
                                    if (!detection.installed) "Install Minecraft from Google Play first" else "Needs the Google Play version",
                                    fontSize = 10.sp, color = AerixSurface.textMuted
                                )
                            }
                        },
                        onClick = {
                            menu = false
                            if (detection.allowed() || hasSaved) EditionState.set(context, Edition.BEDROCK)
                            else Toast.makeText(
                                context,
                                if (!detection.installed) "Bedrock needs Minecraft installed from Google Play on this phone." else "Bedrock works only with the copy installed from Google Play.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
    }
    Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF0A0614))) {
        if (edition == Edition.BEDROCK && (detection.allowed() || hasSaved)) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) { switcher() }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (edition == Edition.BEDROCK && (detection.allowed() || hasSaved)) BedrockHome(detection, navigate) else BlancHome(activity, navigate, switcher)
        }
    }
}

private val BedrockBrush = Brush.linearGradient(listOf(Color(0xFF0E7C6B), Color(0xFF1FB89A), Color(0xFF6FE3C8)))

@Composable
private fun BedrockHome(detection: BedrockDetector.Result, navigate: (LauncherSection) -> Unit) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val play = {
        // Opens the installed Minecraft exactly as its own icon would. Nothing in it is changed.
        val intent = context.packageManager.getLaunchIntentForPackage(BedrockDetector.PACKAGE)
        if (intent != null) context.startActivity(intent) else Toast.makeText(context, "Could not open Minecraft", Toast.LENGTH_LONG).show()
    }
    Column(Modifier.fillMaxSize().background(Blanc.ink).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Home", "Servers", "Browse").forEachIndexed { i, t ->
                val on = tab == i
                Text(
                    t, color = if (on) Color.White else Blanc.dim, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).background(if (on) BedrockBrush else Brush.linearGradient(listOf(Blanc.card, Blanc.card)))
                        .clickable { tab = i }.padding(horizontal = 16.dp, vertical = 7.dp)
                )
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (tab) {
                0 -> {
                    val shape = RoundedCornerShape(24.dp)
                    Box(Modifier.fillMaxWidth().height(170.dp).clip(shape).background(Brush.linearGradient(listOf(Color(0xFF062E2A), Color(0xFF0A4A42), Color(0xFF0B1F2E))))
                        .border(BorderStroke(1.dp, Color(0x5535D0B0)), shape)) {
                        CubeArt(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.5f))
                        Column(Modifier.align(Alignment.CenterStart).padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("BEDROCK EDITION", color = Color(0xFF6FE3C8), fontSize = 10.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                            Text(if (detection.installed) "Minecraft ${detection.versionName}" else "Minecraft not installed", color = Blanc.ivory, fontSize = 22.sp, fontWeight = FontWeight.Black)
                            Text(if (detection.installed) "Installed and ready" else "Pick a saved version below and tap Switch", color = if (detection.installed) Color(0xFF4CD964) else Blanc.amber, fontSize = 11.sp)
                            Spacer(Modifier.height(4.dp))
                            val pill = RoundedCornerShape(50)
                            Row(
                                Modifier.height(46.dp).clip(pill).background(BedrockBrush).border(BorderStroke(1.dp, Color(0x66FFFFFF)), pill)
                                    .clickable(enabled = detection.installed, onClick = play).padding(horizontal = 26.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) { Text(if (detection.installed) "PLAY" else "NOT INSTALLED", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp) }
                        }
                    }
                    BedrockVersionsCard()
                }
                1 -> {
                    BedrockInfoCard("Play with friends", "Same Wi-Fi: open your world in Bedrock and friends nearby see it under Friends > LAN. Far away: Bedrock uses UDP, which the free tunnel does not carry yet, so remote Bedrock play needs another tunnel.")
                    BedrockInfoCard("Crossplay server", "A Paper server with the Geyser plugin lets Bedrock players join a Java server. You can already create the Paper server in Hosting; Geyser is added as a plugin there.")
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(BedrockBrush).clickable { navigate(LauncherSection.HOST) }.padding(16.dp),
                        horizontalArrangement = Arrangement.Center
                    ) { Text("OPEN HOSTING", color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp, letterSpacing = 1.sp) }
                }
                else -> {
                    BedrockBrowse()
                }
            }
        }
    }
}

@Composable
private fun BedrockInfoCard(title: String, text: String) {
    Surface(shape = RoundedCornerShape(16.dp), color = Blanc.card, border = BorderStroke(1.dp, Blanc.line), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = AerixSurface.textPrimary, fontWeight = FontWeight.SemiBold)
            Text(text, color = AerixSurface.textSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun BedrockVersionsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var versions by remember { mutableStateOf(emptyList<BedrockVersions.Version>()) }
    var askDowngrade by remember { mutableStateOf<BedrockVersions.Version?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh) { versions = withContext(Dispatchers.IO) { BedrockVersions.list(context) } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { BedrockVersions.importFrom(context, uri) } }
            busy = false
            r.onSuccess { Toast.makeText(context, "Added Minecraft ${it.versionName}", Toast.LENGTH_LONG).show(); refresh++ }
                .onFailure { Toast.makeText(context, it.message ?: "Could not add that file", Toast.LENGTH_LONG).show() }
        }
    }
    Surface(shape = RoundedCornerShape(16.dp), color = AerixSurface.panel, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Versions", color = AerixSurface.textPrimary, fontWeight = FontWeight.SemiBold)
            Text(
                "Add Bedrock builds you already own (an .apk, or an .xapk / .apks bundle). A build is accepted only if it is signed by the same key as the Minecraft from Google Play on this phone.",
                color = AerixSurface.textSecondary, fontSize = 12.sp
            )
            val installed = remember { BedrockDetector.detect(context) }
            if (installed.allowed() && versions.none { it.versionCode == installed.versionCode }) {
                Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { BedrockVersions.saveInstalled(context) } }
                        busy = false
                        r.onSuccess { Toast.makeText(context, "Saved Minecraft ${it.versionName}", Toast.LENGTH_LONG).show(); refresh++ }
                            .onFailure { Toast.makeText(context, it.message ?: "Could not save", Toast.LENGTH_LONG).show() }
                    }
                }) { Text(if (busy) "Saving..." else "Save the installed version (${installed.versionName})") }
                Text("Keeps this version in the launcher, so it is still here after Google Play updates Minecraft.", color = AerixSurface.textMuted, fontSize = 11.sp)
            }
            OutlinedButton(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }) { Text(if (busy) "Checking..." else "Add another version from a file") }
            if (versions.isEmpty()) {
                Text("No versions added yet.", color = AerixSurface.textMuted, fontSize = 11.sp)
            }
            versions.forEach { v ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Minecraft ${v.versionName}", color = AerixSurface.textPrimary, fontSize = 13.sp)
                        Text("build ${v.versionCode} - ${v.sizeBytes / (1024 * 1024)} MB", color = AerixSurface.textMuted, fontSize = 10.sp)
                    }
                    val cur = remember(refresh) { BedrockDetector.detect(context) }
                    if (cur.installed && cur.versionCode == v.versionCode) Text("Installed", color = Color(0xFF4CD964), fontSize = 11.sp)
                    else TextButton(onClick = {
                        if (cur.installed && v.versionCode < cur.versionCode) askDowngrade = v
                        else runCatching { BedrockInstaller.install(context, v) }
                            .onFailure { Toast.makeText(context, it.message ?: "Could not install", Toast.LENGTH_LONG).show() }
                    }) { Text("Switch", fontSize = 12.sp) }
                    TextButton(onClick = {
                        runCatching { BedrockVersions.delete(v) }
                            .onFailure { Toast.makeText(context, "Could not remove: ${it.message}", Toast.LENGTH_LONG).show() }
                        refresh++
                    }) { Text("Remove", fontSize = 12.sp) }
                }
            }
            Text("Switch installs the chosen build through Android's own installer. Only builds signed by the same key as Minecraft from Google Play are accepted.", color = AerixSurface.textMuted, fontSize = 11.sp)
            askDowngrade?.let { v ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { askDowngrade = null },
                    title = { Text("Go back to ${v.versionName}?") },
                    text = { Text("Android cannot install an older build over a newer one, so Minecraft has to be uninstalled first. Back up your worlds before you do this: on many phones, uninstalling also deletes the worlds stored with the app. After it is removed, come back here and tap Switch again.") },
                    confirmButton = { TextButton(onClick = { askDowngrade = null; BedrockInstaller.uninstall(context) }) { Text("Uninstall Minecraft") } },
                    dismissButton = { TextButton(onClick = { askDowngrade = null }) { Text("Cancel") } }
                )
            }
        }
    }
}

private val BEDROCK_EXTS = setOf("mcpack", "mcaddon", "mcworld", "mctemplate")

/** Bedrock has no open catalogue, so this opens the official CurseForge Bedrock pages and sends downloaded files to Minecraft. */
@Composable
private fun BedrockBrowse() {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = (uri.lastPathSegment ?: "pack").substringAfterLast('/').substringAfterLast(':').replace(Regex("[^A-Za-z0-9._-]"), "_")
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in BEDROCK_EXTS) { Toast.makeText(context, "Choose a .mcpack, .mcaddon, .mcworld or .mctemplate file", Toast.LENGTH_LONG).show(); return@rememberLauncherForActivityResult }
        runCatching {
            val dir = java.io.File(context.cacheDir, "updates/bedrock").apply { mkdirs() }
            val f = java.io.File(dir, name)
            context.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            val shared = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".updates", f)
            val open = android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(shared, "application/octet-stream")
                .setPackage(BedrockDetector.PACKAGE).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(open)
        }.onFailure { Toast.makeText(context, "Could not open it in Minecraft: ${it.message}", Toast.LENGTH_LONG).show() }
    }
    fun web(url: String) { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    BedrockInfoCard("Find content", "Bedrock content comes from the official CurseForge Bedrock pages. Download a file there, then tap Import below and Minecraft adds it.")
    listOf(
        Triple("Add-ons", "Mobs, items and gameplay changes", "https://www.curseforge.com/minecraft-bedrock/addons"),
        Triple("Texture packs", "Resource packs for Bedrock", "https://www.curseforge.com/minecraft-bedrock/texture-packs"),
        Triple("Worlds and maps", "Adventure maps and builds", "https://www.curseforge.com/minecraft-bedrock/maps"),
        Triple("Skins", "Skin packs", "https://www.curseforge.com/minecraft-bedrock/skins")
    ).forEach { (t, sub, url) ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Blanc.card).border(BorderStroke(1.dp, Blanc.line), RoundedCornerShape(16.dp))
                .clickable { web(url) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(BedrockBrush), contentAlignment = Alignment.Center) { Text("\u2193", color = Color.White, fontWeight = FontWeight.Black) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t, color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(sub, color = Blanc.dim, fontSize = 11.sp)
            }
            Text("OPEN", color = Color(0xFF6FE3C8), fontSize = 11.sp, fontWeight = FontWeight.Black)
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(BedrockBrush).clickable { picker.launch(arrayOf("*/*")) }.padding(16.dp),
        horizontalArrangement = Arrangement.Center
    ) { Text("IMPORT INTO MINECRAFT", color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp, letterSpacing = 1.sp) }
}
