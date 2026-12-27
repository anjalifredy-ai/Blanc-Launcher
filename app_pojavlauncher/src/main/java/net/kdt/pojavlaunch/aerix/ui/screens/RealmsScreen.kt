package net.kdt.pojavlaunch.aerix.ui.screens

import net.kdt.pojavlaunch.aerix.ui.pressClickable
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.aerix.bridge.PojavInstanceBridge
import net.kdt.pojavlaunch.aerix.bridge.PojavLaunchBridge
import net.kdt.pojavlaunch.aerix.hosting.HostClient
import net.kdt.pojavlaunch.aerix.hosting.HostStatus
import net.kdt.pojavlaunch.aerix.hosting.ServerCatalog
import net.kdt.pojavlaunch.aerix.hosting.ServerSoftware
import net.kdt.pojavlaunch.aerix.multiplayer.MultiplayerService
import net.kdt.pojavlaunch.aerix.multiplayer.RoomCode
import net.kdt.pojavlaunch.aerix.ui.LauncherSection
import java.net.ServerSocket

/** This phone's address on the local network (Wi-Fi or hotspot), or null. */
internal fun vpnIp(): String? = runCatching {
    java.net.NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && (it.name.startsWith("zt") || it.name.startsWith("tun")) }
        .flatMap { it.inetAddresses.toList() }
        .firstOrNull { it is java.net.Inet4Address }?.hostAddress
}.getOrNull()

internal fun localIp(): String? = runCatching {
    java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }?.hostAddress
}.getOrNull()

private class Realm(val name: String, val slots: Int, val serverId: String, val version: String)

private fun loadRealms(c: Context): List<Realm> =
    c.getSharedPreferences("blanc_realms", Context.MODE_PRIVATE).getString("list2", "").orEmpty()
        .split(";").mapNotNull { e -> e.split("|").takeIf { it.size == 4 }?.let { Realm(it[0], it[1].toIntOrNull() ?: 10, it[2], it[3]) } }

private fun saveRealms(c: Context, l: List<Realm>) {
    c.getSharedPreferences("blanc_realms", Context.MODE_PRIVATE).edit()
        .putString("list2", l.joinToString(";") { it.name + "|" + it.slots + "|" + it.serverId + "|" + it.version }).apply()
}

private fun joinedRealms(c: Context): List<String> =
    c.getSharedPreferences("blanc_realms", Context.MODE_PRIVATE).getString("joined", "").orEmpty().split(";").filter { it.isNotBlank() }

private fun rememberJoined(c: Context, a: String) {
    val l = (listOf(a) + joinedRealms(c).filter { it != a }).take(8)
    c.getSharedPreferences("blanc_realms", Context.MODE_PRIVATE).edit().putString("joined", l.joinToString(";")).apply()
}

private fun worldRealms(c: Context): List<Pair<String, String>> =
    c.getSharedPreferences("blanc_realms", Context.MODE_PRIVATE).getString("wlist", "").orEmpty()
        .split(";").mapNotNull { e -> e.split("|").takeIf { it.isNotEmpty() && it[0].isNotBlank() }?.let { it[0] to it.getOrElse(1) { "" } } }

private fun saveWorldRealms(c: Context, l: List<Pair<String, String>>) {
    c.getSharedPreferences("blanc_realms", Context.MODE_PRIVATE).edit().putString("wlist", l.joinToString(";") { it.first + "|" + it.second }).apply()
}

@Composable
fun RealmsScreen(activity: FragmentActivity, navigate: (LauncherSection) -> Unit) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var status by remember { mutableStateOf(HostStatus()) }
    var realms by remember { mutableStateOf(loadRealms(context)) }
    var joined by remember { mutableStateOf(joinedRealms(context)) }
    var name by remember { mutableStateOf("") }
    var slots by remember { mutableFloatStateOf(10f) }
    var address by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var ports by remember { mutableStateOf(emptyMap<String, Int>()) }
    var wrealms by remember { mutableStateOf(worldRealms(context)) }
    var wname by remember { mutableStateOf("") }
    var live by remember { mutableStateOf<String?>(null) }
    var active by remember { mutableStateOf(context.getSharedPreferences("blanc_realms", Context.MODE_PRIVATE).getString("active", "").orEmpty()) }
    var showServer by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            live = withContext(Dispatchers.IO) { runCatching { readE4(java.io.File(net.kdt.pojavlaunch.Tools.DIR_GAME_HOME, "latestlog.txt")) }.getOrNull() }
            val l = live
            if (l != null && active.isNotEmpty() && wrealms.any { it.first == active && it.second != l }) {
                wrealms = wrealms.map { if (it.first == active) it.first to l else it }; saveWorldRealms(context, wrealms)
                val nm = active
                launch(Dispatchers.IO) {
                    val r = net.kdt.pojavlaunch.aerix.cloud.BlancCloud.publish(context, nm, l)
                    if (r == "taken") withContext(Dispatchers.Main) { Toast.makeText(context, "${net.kdt.pojavlaunch.aerix.cloud.BlancCloud.slug(nm)}.blanc is already taken. Rename the realm.", Toast.LENGTH_LONG).show() }
                }
            }
            status = withContext(Dispatchers.IO) { HostClient.status(context) }
            ports = withContext(Dispatchers.IO) { loadRealms(context).associate { r -> r.serverId to (runCatching { HostClient.store(context).get(r.serverId)?.frontPort }.getOrNull() ?: 25565) } }
            delay(1500)
        }
    }
    fun toast(t: String) = Toast.makeText(context, t, Toast.LENGTH_LONG).show()
    fun send(i: Intent) = ContextCompat.startForegroundService(context, i)
    val store = remember { HostClient.store(context) }

    fun turnOn(r: Realm) {
        scope.launch {
            val srv = withContext(Dispatchers.IO) { store.get(r.serverId) }
            if (srv == null) { toast("This realm's server was removed. Create it again."); return@launch }
            if (srv.installed) HostClient.host(context, srv.id) else { toast("Setting up the realm. First time takes a few minutes."); HostClient.install(context, srv.id) }
        }
    }
    fun create() {
        val n = name.trim()
        if (n.isEmpty()) { toast("Give your realm a name"); return }
        if (busy) return
        busy = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val mine = PojavInstanceBridge.selected?.versionId
                    // Paper is much lighter on a phone than the plain server, so use it when it has the version.
                    val paper = runCatching { ServerCatalog.versions(ServerSoftware.PAPER) }.getOrDefault(emptyList())
                    val soft: ServerSoftware
                    val v: String
                    if (paper.isNotEmpty()) { soft = ServerSoftware.PAPER; v = if (mine != null && mine in paper) mine else paper.first() }
                    else { val all = ServerCatalog.versions(ServerSoftware.VANILLA); soft = ServerSoftware.VANILLA; v = if (mine != null && mine in all) mine else all.first() }
                    val srv = store.create(n, soft, v, true)
                    srv.maxPlayers = slots.toInt(); srv.viewDistance = 5; srv.onlineMode = false; srv.autoSleep = false; srv.tunnelEnabled = true
                    store.save(srv)
                    Realm(n, slots.toInt(), srv.id, v)
                }
            }
            busy = false
            res.onSuccess { r ->
                realms = listOf(r) + realms.filter { it.name != n }
                saveRealms(context, realms); name = ""
                HostClient.install(context, r.serverId)
                toast("Creating realm on Minecraft ${r.version}. Players need the same version.")
            }.onFailure { toast("Could not create: ${it.message}") }
        }
    }
    fun join(addr: String) {
        val direct = addr.trim()
        if (Regex("""^[A-Za-z0-9.\-]+:\d{2,5}$""").matches(direct) || Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(direct)) {
            // A same-network address (like 192.168.1.5:25565) needs no relay: connect straight to it.
            rememberJoined(context, direct); joined = joinedRealms(context)
            PojavLaunchBridge.play(activity, if (direct.contains(':')) direct else "$direct:25565")
            return
        }
        if (net.kdt.pojavlaunch.aerix.worldshare.WorldSharePolicy.isJoinAddress(direct) && !direct.endsWith(".blanc")) {
            rememberJoined(context, direct); joined = joinedRealms(context)
            PojavLaunchBridge.play(activity, direct)
            return
        }
        if (RoomCode.decode(addr) == null && net.kdt.pojavlaunch.aerix.cloud.BlancCloud.validName(direct)) {
            scope.launch {
                val real = withContext(Dispatchers.IO) { net.kdt.pojavlaunch.aerix.cloud.BlancCloud.resolve(direct) }
                if (real == null) toast("No live realm called ${net.kdt.pojavlaunch.aerix.cloud.BlancCloud.slug(direct)}.blanc") else {
                    rememberJoined(context, direct); joined = joinedRealms(context)
                    PojavLaunchBridge.play(activity, real)
                }
            }
            return
        }
        if (RoomCode.decode(addr) == null) { toast("Not a valid realm address. Example: myrealm-1A4S6.blanc"); return }
        val port = runCatching { ServerSocket(0).use { it.localPort } }.getOrDefault(25599)
        send(Intent(context, MultiplayerService::class.java).setAction(MultiplayerService.ACTION_JOIN)
            .putExtra(MultiplayerService.EXTRA_CODE, addr).putExtra(MultiplayerService.EXTRA_LOCAL_PORT, port))
        rememberJoined(context, addr); joined = joinedRealms(context)
        PojavLaunchBridge.play(activity, "127.0.0.1:$port")
    }

    Box(Modifier.fillMaxSize().background(Blanc.ink).background(Brush.radialGradient(listOf(Color(0x444CAF50), Color.Transparent), radius = 900f))) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text("BLANC REALMS", color = Blanc.dim, fontSize = 10.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                Text("Your own realm", color = Blanc.ivory, fontSize = 24.sp, fontWeight = FontWeight.Black)
                Text("Share your own world with friends over the internet. Start the realm, open your world to LAN, and send the address.", color = Blanc.dim, fontSize = 11.sp)
            }
            Card(Modifier.fillMaxWidth(), "NEW WORLD REALM") {
                OutlinedTextField(wname, { wname = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Realm name") })
                Text("Uses your selected instance. Fabric instances get e4mc world sharing automatically.", color = Blanc.dim, fontSize = 11.sp)
                Pill("CREATE REALM", true) {
                    val n = wname.trim()
                    if (n.isEmpty()) toast("Give your realm a name") else {
                        wrealms = listOf(n to "") + wrealms.filter { it.first != n }; saveWorldRealms(context, wrealms); wname = ""
                    }
                }
            }
            wrealms.forEach { (rn, last) ->
                val on = active == rn && live != null
                Card(Modifier.fillMaxWidth(), rn.uppercase()) {
                    val shown = if (on) live else last.ifBlank { null }
                    Text("${net.kdt.pojavlaunch.aerix.cloud.BlancCloud.slug(rn)}.blanc", color = Color(0xFFB7A9FF), fontSize = 15.sp, fontWeight = FontWeight.Black,
                        modifier = Modifier.pressClickable { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Realm", "${net.kdt.pojavlaunch.aerix.cloud.BlancCloud.slug(rn)}.blanc")); toast("Copied") })
                    Text("Stable name. Friends can always join with this while the realm is live.", color = Blanc.dim, fontSize = 11.sp)
                    if (shown != null) {
                        Text(shown, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black,
                            modifier = Modifier.pressClickable { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Realm", shown)); toast("Copied") })
                        Text(if (on) "Live now. Friends paste this in JOIN A REALM." else "Last address. It changes each time you start the realm.", color = if (on) Color(0xFF6FE3C8) else Blanc.dim, fontSize = 11.sp)
                        Pill("COPY ADDRESS", false) {
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Realm", shown)); toast("Copied")
                        }
                    } else Text("Not started yet. Tap START REALM, then Esc > Open to LAN in your world.", color = Blanc.dim, fontSize = 11.sp)
                    Pill("START REALM", true) {
                        active = rn; context.getSharedPreferences("blanc_realms", Context.MODE_PRIVATE).edit().putString("active", rn).apply()
                        scope.launch {
                            ensureE4all()?.let { toast(it) }
                            PojavLaunchBridge.play(activity)
                        }
                    }
                    Pill("DELETE", false) { wrealms = wrealms.filter { it.first != rn }; saveWorldRealms(context, wrealms) }
                }
            }
            Pill(if (showServer) "HIDE DEDICATED SERVER" else "ADVANCED: DEDICATED SERVER", false) { showServer = !showServer }
            if (showServer) Card(Modifier.fillMaxWidth(), "CREATE REALM") {
                OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Realm name") })
                Text("Player slots: ${slots.toInt()}", color = Blanc.ivory, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Slider(slots, { slots = it }, valueRange = 2f..MultiplayerService.MAX_REALM_SLOTS.toFloat())
                Text("Uses the version of your selected instance. Offline accounts can join.", color = Blanc.dim, fontSize = 11.sp)
                Pill(if (busy) "CREATING..." else "CREATE REALM", true) { create() }
            }
            if (showServer) realms.forEach { r ->
                val fp = ports[r.serverId] ?: 25565
                val mine = status.serverId == r.serverId
                val st = if (mine) status.state else HostStatus.OFF
                val port = if (mine) status.publicAddress.substringAfterLast(':', "").toIntOrNull() else null
                val addr = port?.let { RoomCode.address(r.name, RoomCode.encode(0, it, 0)) }
                Card(Modifier.fillMaxWidth(), r.name.uppercase()) {
                    Text("Minecraft ${r.version} · ${r.slots} slots · " + when (st) {
                        HostStatus.RUNNING, HostStatus.SLEEPING -> if (mine && status.players >= 0) "online ${status.players}/${r.slots}" else "online"
                        HostStatus.OFF -> "off"
                        else -> st.lowercase()
                    }, color = Blanc.dim, fontSize = 11.sp)
                    if (mine && st != HostStatus.OFF && addr == null) Text(status.message.ifBlank { "Getting your address..." }, color = Blanc.amber, fontSize = 11.sp)
                    val lan = remember(st) { localIp() }
                    val vpn = remember(st) { vpnIp() }
                    if (mine && st != HostStatus.OFF && vpn != null) Text("Friends network (ZeroTier): $vpn:$fp  (tap to copy)", color = Color(0xFF6FE3C8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.pressClickable { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Address", "$vpn:$fp")); toast("Copied $vpn:$fp") })
                    if (mine && st != HostStatus.OFF && lan != null) Text("Same Wi-Fi or hotspot: $lan:$fp  (tap to copy)", color = Blanc.rose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.pressClickable { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Address", "$lan:$fp")); toast("Copied $lan:$fp") })
                    if (addr != null) {
                        Text(addr, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        Pill("COPY ADDRESS", false) {
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Realm", addr)); toast("Copied")
                        }
                        Pill("PLAY IN MY REALM", true) { join(addr) }
                    }
                    if (mine && st != HostStatus.OFF && st != HostStatus.ERROR) Pill("PLAY ON THIS PHONE", true) { join("127.0.0.1:$fp") }
                    if (st == HostStatus.OFF || !mine) Pill("TURN ON", true) { turnOn(r) }
                    else if (st == HostStatus.ERROR) Pill("RETRY", true) { turnOn(r) }
                    else Pill("TURN OFF", false) { HostClient.stopHosting(context, r.serverId) }
                    Pill("DELETE", false) {
                        scope.launch(Dispatchers.IO) { runCatching { HostClient.stopHosting(context, r.serverId); store.delete(r.serverId) } }
                        realms = realms.filter { it.serverId != r.serverId }; saveRealms(context, realms)
                    }
                }
            }
            ZeroTierCard(::toast)
            Card(Modifier.fillMaxWidth(), "JOIN A REALM") {
                OutlinedTextField(address, { address = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("xyz.e4mc.link or myrealm-1A4S6.blanc") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None))
                Pill("JOIN REALM", true) { join(address) }
                joined.forEach { a ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Blanc.cardHi).pressClickable { join(a) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(Blanc.hero), contentAlignment = Alignment.Center) { Text("▶", color = Color.White, fontSize = 11.sp) }
                        Spacer(Modifier.width(10.dp))
                        Text(a, color = Blanc.ivory, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("JOIN", color = Blanc.violet, fontSize = 11.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ZeroTierCard(toast: (String) -> Unit) {
    val context = LocalContext.current
    var netId by remember { mutableStateOf(context.getSharedPreferences("blanc_realms", Context.MODE_PRIVATE).getString("zt", "").orEmpty()) }
            Card(Modifier.fillMaxWidth(), "FRIENDS NETWORK (ZEROTIER)") {
                Text("Fast play for far friends with low ping. Everyone installs the free ZeroTier app and joins one network.", color = Blanc.dim, fontSize = 11.sp)
                OutlinedTextField(netId, { netId = it.trim(); context.getSharedPreferences("blanc_realms", Context.MODE_PRIVATE).edit().putString("zt", netId).apply() },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("16-character Network ID") })
                Pill("JOIN NETWORK IN ZEROTIER", true) {
                    val pm = context.packageManager
                    val installed = pm.getLaunchIntentForPackage("com.zerotier.one") != null
                    val i = when {
                        !installed -> Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=com.zerotier.one"))
                        netId.length == 16 -> Intent(Intent.ACTION_VIEW, android.net.Uri.parse("zerotier://join/$netId")).setPackage("com.zerotier.one")
                        else -> pm.getLaunchIntentForPackage("com.zerotier.one")!!
                    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(i) }.onFailure {
                        runCatching { context.startActivity(pm.getLaunchIntentForPackage("com.zerotier.one")!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
                Pill("COPY INVITE FOR FRIENDS", false) {
                    val invite = "Join my Blanc realm: 1) Install ZeroTier One. 2) Add network " + (netId.ifBlank { "<network id>" }) +
                        " and connect. 3) In Blanc Launcher > Realms > Join, enter my ZeroTier address with :25565"
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Invite", invite)); toast("Invite copied")
                }
            }
}
