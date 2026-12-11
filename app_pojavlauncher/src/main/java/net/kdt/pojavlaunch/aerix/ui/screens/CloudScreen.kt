package net.kdt.pojavlaunch.aerix.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.aerix.cloud.CloudServer
import net.kdt.pojavlaunch.aerix.cloud.CloudState
import net.kdt.pojavlaunch.aerix.cloud.FalixClient
import net.kdt.pojavlaunch.aerix.cloud.PteroClient
import net.kdt.pojavlaunch.aerix.ui.LauncherSection

private const val PREFS = "blanc_cloud_panel"

/** Your own cloud servers (any host that runs a Pterodactyl panel): list, start, stop, console, address. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CloudScreen(navigate: (LauncherSection) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(prefs.getString("url", "").orEmpty()) }
    var key by remember { mutableStateOf(prefs.getString("key", "").orEmpty()) }
    var servers by remember { mutableStateOf<List<CloudServer>>(emptyList()) }
    var connected by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val states = remember { mutableStateMapOf<String, CloudState>() }
    val logs = remember { mutableStateMapOf<String, String>() }
    val cmds = remember { mutableStateMapOf<String, String>() }

    fun falix() = FalixClient.isFalixKey(key)
    fun apiList(): List<CloudServer> = if (falix()) FalixClient.list(key.trim()) else PteroClient.list(PteroClient.normalize(url), key.trim())
    fun apiState(id: String) = if (falix()) FalixClient.state(key.trim(), id) else PteroClient.state(url, key, id)
    fun apiPower(id: String, sig: String) = if (falix()) FalixClient.power(key.trim(), id, sig) else PteroClient.power(url, key, id, sig)
    fun apiCommand(id: String, c: String) = if (falix()) FalixClient.command(key.trim(), id, c) else PteroClient.command(url, key, id, c)
    fun apiLog(id: String) = if (falix()) FalixClient.log(key.trim(), id) else PteroClient.log(url, key, id)

    fun toast(t: String) = Toast.makeText(context, t, Toast.LENGTH_LONG).show()
    var newName by remember { mutableStateOf("") }
    var newVersion by remember { mutableStateOf("") }
    var newApp by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf("") }
    val apps = remember { mutableStateListOf<FalixClient.App>() }
    val props = remember { mutableStateMapOf<String, MutableMap<String, String>>() }
    var iconFor by remember { mutableStateOf("") }
    val pickIcon = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val sid = iconFor
        if (uri != null && sid.isNotEmpty()) scope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = context.contentResolver.openInputStream(uri).use { android.graphics.BitmapFactory.decodeStream(it) } ?: error("Could not read that image")
                    val side = minOf(bmp.width, bmp.height)
                    val sq = android.graphics.Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
                    val small = android.graphics.Bitmap.createScaledBitmap(sq, 64, 64, true)
                    val out = java.io.ByteArrayOutputStream(); small.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    FalixClient.uploadIcon(key.trim(), sid, out.toByteArray())
                    "Logo uploaded. Restart the server to see it."
                }.getOrElse { "Logo failed: ${it.message}" }
            }
            toast(msg)
        }
    }
    fun connect() {
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { (if (falix()) "" else PteroClient.normalize(url)) to apiList() }
            }
            busy = false
            r.onSuccess { (b, l) ->
                if (!falix()) url = b
                servers = l; connected = true
                prefs.edit().putString("url", b).putString("key", key.trim()).apply()
                if (l.isEmpty()) toast("Connected, but this account has no servers")
            }.onFailure { connected = false; toast(it.message ?: "Could not connect") }
        }
    }
    LaunchedEffect(Unit) { if (key.isNotEmpty() && (url.isNotEmpty() || falix())) connect() }
    LaunchedEffect(connected, servers) {
        while (connected) {
            servers.forEach { sv ->
                withContext(Dispatchers.IO) { runCatching { apiState(sv.id) }.getOrNull() }?.let { states[sv.id] = it }
            }
            delay(5000)
        }
    }
    fun act(id: String, what: () -> Unit) {
        scope.launch { withContext(Dispatchers.IO) { runCatching(what) }.onFailure { toast(it.message ?: "Failed") } }
    }
    fun copy(t: String) {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Address", t)); toast("Copied")
    }

    Box(Modifier.fillMaxSize().background(Blanc.ink).background(Brush.radialGradient(listOf(Color(0x444CAF50), Color.Transparent), radius = 900f))) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text("BLANC CLOUD", color = Blanc.dim, fontSize = 10.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                Text("Your cloud servers", color = Blanc.ivory, fontSize = 24.sp, fontWeight = FontWeight.Black)
                Text("Connect your own account on a Minecraft host that uses a Pterodactyl panel. Start, stop and manage your server from here.", color = Blanc.dim, fontSize = 11.sp)
            }
            if (connected && falix()) LaunchedEffect(connected) {
                if (apps.isEmpty()) withContext(Dispatchers.IO) { runCatching { FalixClient.apps(key.trim()) } }.onSuccess { apps.clear(); apps.addAll(it) }
            }
            if (!connected) Card(Modifier.fillMaxWidth(), "CONNECT YOUR PANEL") {
                OutlinedTextField(url, { url = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Panel link (leave empty for FalixNodes)") })
                OutlinedTextField(key, { key = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("API key (flx_live_... or ptlc_...)") }, visualTransformation = PasswordVisualTransformation())
                Text("FalixNodes: dashboard > Tools > API keys, paste the key, leave the link empty. Other hosts: Account > API Credentials in their panel. The key stays on this phone.", color = Blanc.dim, fontSize = 11.sp)
                Pill(if (busy) "CONNECTING..." else "CONNECT", true) { if (!busy && key.isNotBlank() && (url.isNotBlank() || falix())) connect() }
            } else {
                if (falix()) Card(Modifier.fillMaxWidth(), "CREATE A SERVER (FREE PLAN)") {
                    OutlinedTextField(newName, { newName = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Server name") })
                    if (apps.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        apps.forEach { a -> Pill(a.name, newApp == a.id) { newApp = a.id } }
                    } else Text("Loading the software list...", color = Blanc.dim, fontSize = 11.sp)
                    OutlinedTextField(newVersion, { newVersion = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Minecraft version (empty = latest, try 1.21.1)") })
                    Pill(if (creating.isNotEmpty()) "CREATING... $creating" else "CREATE", true) {
                        if (creating.isEmpty() && newName.isNotBlank() && newApp.isNotEmpty()) scope.launch {
                            creating = "starting"
                            val res = withContext(Dispatchers.IO) { runCatching { FalixClient.create(key.trim(), newName.trim(), newApp, newVersion) } }
                            res.onFailure { toast(it.message ?: "Could not create"); creating = "" }
                            res.onSuccess { job ->
                                var tries = 0
                                while (job.isNotEmpty() && tries < 60) {
                                    val st = withContext(Dispatchers.IO) { runCatching { FalixClient.createStatus(key.trim(), job) }.getOrDefault("working") }
                                    creating = st
                                    if (st.lowercase().let { it.contains("ready") || it.contains("complete") || it.contains("success") || it.contains("fail") || it.contains("error") }) break
                                    delay(3000); tries++
                                }
                                creating = ""
                                withContext(Dispatchers.IO) { runCatching { apiList() } }.onSuccess { servers = it }
                                toast("Done. Your server list was refreshed.")
                            }
                        }
                    }
                    Text("The free plan allows one server per account. Errors from Falix are shown as they are.", color = Blanc.dim, fontSize = 10.sp)
                }
                servers.forEach { sv ->
                    val st = states[sv.id]
                    val on = st?.state == "running"
                    Card(Modifier.fillMaxWidth(), sv.name.uppercase()) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).clip(CircleShape).background(if (on) Color(0xFF3DDC84) else if (st == null) Blanc.dim else Color(0xFFFFB454)))
                            Text("  " + (st?.state ?: "checking...") + (if (on && st != null) "  ·  ${st.memoryMb} MB" else ""), color = Blanc.ivory, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        if (sv.address.isNotEmpty()) Text(sv.address, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black, modifier = Modifier.clickable { copy(sv.address) })
                        Pill(if (on) "STOP" else "START", !on) { act(sv.id) { apiPower(sv.id, if (on) "stop" else "start") } }
                        Pill("RESTART", false) { act(sv.id) { apiPower(sv.id, "restart") } }
                        OutlinedTextField(cmds[sv.id].orEmpty(), { cmds[sv.id] = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Console command (say hi, op Steve)") })
                        Pill("SEND COMMAND", false) {
                            val c = cmds[sv.id].orEmpty().trim()
                            if (c.isNotEmpty()) { act(sv.id) { apiCommand(sv.id, c) }; cmds[sv.id] = "" }
                        }
                        Pill(if (logs.containsKey(sv.id)) "REFRESH LOG" else "SHOW LOG", false) {
                            scope.launch {
                                withContext(Dispatchers.IO) { runCatching { apiLog(sv.id) } }
                                    .onSuccess { logs[sv.id] = it }.onFailure { toast(it.message ?: "Could not read the log") }
                            }
                        }
                        logs[sv.id]?.let { Text(it, color = Blanc.ivory, fontSize = 10.sp, fontFamily = FontFamily.Monospace) }
                        if (falix()) {
                            val pm = props.getOrPut(sv.id) { mutableMapOf() }
                            Pill(if (props.containsKey(sv.id) && pm.isNotEmpty()) "SETTINGS LOADED" else "LOAD SETTINGS", false) {
                                scope.launch {
                                    withContext(Dispatchers.IO) { runCatching { FalixClient.properties(key.trim(), sv.id) } }
                                        .onSuccess { props[sv.id] = it.toMutableMap() }.onFailure { toast(it.message ?: "Could not load settings") }
                                }
                            }
                            if (pm.isNotEmpty()) {
                                val online = pm["online-mode"] != "false"
                                Pill("Online mode: " + (if (online) "ON (needs real accounts)" else "OFF (cracked allowed)"), false) { pm["online-mode"] = if (online) "false" else "true"; props[sv.id] = pm.toMutableMap() }
                                OutlinedTextField(pm["motd"].orEmpty(), { props[sv.id] = pm.toMutableMap().also { m -> m["motd"] = it } }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("MOTD (text under the server name)") })
                                OutlinedTextField(pm["max-players"].orEmpty(), { props[sv.id] = pm.toMutableMap().also { m -> m["max-players"] = it.filter { c -> c.isDigit() } } }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Max players") })
                                Pill("SAVE SETTINGS", true) {
                                    scope.launch {
                                        val send = pm.filterKeys { it in setOf("online-mode", "motd", "max-players") }
                                        withContext(Dispatchers.IO) { runCatching { FalixClient.setProperties(key.trim(), sv.id, send) } }
                                            .onSuccess { toast("Saved. Restart the server to apply.") }.onFailure { toast(it.message ?: "Could not save") }
                                    }
                                }
                            }
                            Pill("SET SERVER LOGO", false) { iconFor = sv.id; pickIcon.launch("image/*") }
                            Text("Plugins (Paper servers)", color = Blanc.dim, fontSize = 10.sp)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("viaversion" to "ViaVersion", "viabackwards" to "ViaBackwards", "viarewind" to "ViaRewind", "essentialsx" to "EssentialsX").forEach { (slug, label) ->
                                    Pill("+ $label", false) {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { runCatching { FalixClient.installPlugin(key.trim(), sv.id, slug) } }
                                                .onSuccess { toast("$label added. Restart the server.") }.onFailure { toast(it.message ?: "Could not add $label") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Pill("DISCONNECT", false) {
                    connected = false; servers = emptyList(); states.clear(); logs.clear(); key = ""
                    prefs.edit().remove("key").apply()
                }
            }
            Text("Blanc only talks to a panel you connect yourself. It creates a server only when you press Create, on your own account. It never makes accounts.", color = Blanc.dim, fontSize = 10.sp)
        }
    }
}
