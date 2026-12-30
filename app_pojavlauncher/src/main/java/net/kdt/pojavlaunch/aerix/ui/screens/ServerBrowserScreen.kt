package net.kdt.pojavlaunch.aerix.ui.screens

import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.aerix.servers.DirServer
import net.kdt.pojavlaunch.aerix.servers.LiveStatus
import net.kdt.pojavlaunch.aerix.servers.SavedServer
import net.kdt.pojavlaunch.aerix.servers.SavedServers
import net.kdt.pojavlaunch.aerix.servers.ServerAddress
import net.kdt.pojavlaunch.aerix.servers.ServerDirectory
import net.kdt.pojavlaunch.aerix.servers.ServersDat
import net.kdt.pojavlaunch.aerix.ui.pressClickable

private val gate = Semaphore(4)
private val FILTERS = listOf("All", "India", "Cracked", "Premium")

private fun decodeIcon(data: String?): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val b = Base64.decode(data!!.substringAfter("base64,"), Base64.DEFAULT)
    android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap()
}.getOrNull()

/** Browse public Java servers (India first, premium and cracked), see who is online and add one to Minecraft's server list. */
@Composable
fun ServerBrowserScreen(activity: FragmentActivity) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var all by remember { mutableStateOf(ServerDirectory.bundled) }
    var filter by rememberSaveable { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    val live = remember { mutableStateMapOf<String, LiveStatus?>() }
    var custom by remember { mutableStateOf<DirServer?>(null) }

    LaunchedEffect(Unit) {
        all = withContext(Dispatchers.IO) { ServerDirectory.load() }
        loading = false
    }

    fun add(s: DirServer) {
        scope.launch(Dispatchers.IO) {
            val msg = runCatching {
                val inst = net.kdt.pojavlaunch.instances.Instances.loadSelectedInstance()
                    ?: return@runCatching "Create or select an instance first."
                val added = ServersDat.add(inst.gameDirectory, s.name, s.address)
                val saved = SavedServers.load(ctx)
                if (saved.none { it.address.equals(s.address, true) } && saved.size < 100)
                    SavedServers.save(ctx, saved + SavedServer(SavedServers.newId(), s.name, s.address))
                if (added) "${s.name} added. Open Minecraft > Multiplayer." else "${s.name} is already in your Minecraft list."
            }.getOrElse { "Could not add: ${it.message}" }
            withContext(Dispatchers.Main) { Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }
        }
    }

    val q = query.trim().lowercase()
    val shown = all.filter { s ->
        (when (filter) { "India" -> s.region == "IN"; "Cracked" -> s.mode != "PREMIUM"; "Premium" -> s.mode != "CRACKED"; else -> true }) &&
            (q.isEmpty() || s.name.lowercase().contains(q) || s.address.lowercase().contains(q) || s.tags.lowercase().contains(q))
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Text("Browse servers", color = Blanc.ivory, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Tap Add and the server shows up in Minecraft's multiplayer list.", color = Blanc.dim, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text("Search, or type any server address") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                val a = query.trim()
                if (ServerAddress.parse(a) != null && shown.isEmpty()) custom = DirServer(a, a, "GLOBAL", "BOTH", "Custom", "")
            }),
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FILTERS.forEach { f ->
                Text(f, color = if (f == filter) Color.White else Blanc.dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (f == filter) Blanc.violet else Blanc.card)
                        .pressClickable { filter = f }.padding(horizontal = 14.dp, vertical = 7.dp))
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp), color = Blanc.violet)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            val extra = custom
            if (extra != null) item(key = "custom") { ServerCard(extra, live, ::add) }
            if (shown.isEmpty() && extra == null) item {
                val a = query.trim()
                if (ServerAddress.parse(a) != null)
                    Text("No match. Press search to add \"$a\" as a custom server.", color = Blanc.dim, fontSize = 12.sp)
                else Text("No servers match.", color = Blanc.dim, fontSize = 12.sp)
            }
            items(shown, key = { it.address.lowercase() }) { s -> ServerCard(s, live, ::add) }
            item { Text("Cracked servers let you join without a paid account. Server owners run these, not Blanc.", color = Blanc.dim, fontSize = 10.sp) }
        }
    }
}

@Composable
private fun ServerCard(s: DirServer, live: MutableMap<String, LiveStatus?>, onAdd: (DirServer) -> Unit) {
    val key = s.address.lowercase()
    LaunchedEffect(key) {
        if (!live.containsKey(key)) live[key] = withContext(Dispatchers.IO) { gate.withPermit { ServerDirectory.status(s.address) } }
    }
    val st = live[key]
    val icon = remember(st?.icon) { decodeIcon(st?.icon) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Blanc.card).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Blanc.cardHi), contentAlignment = Alignment.Center) {
            if (icon != null) Image(icon, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(s.name.take(1).uppercase(), color = Blanc.violet, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.name, color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                Spacer(Modifier.width(6.dp))
                Badge(when (s.mode) { "PREMIUM" -> "Premium"; "CRACKED" -> "Cracked"; else -> "Both" }, if (s.mode == "PREMIUM") Blanc.amber else Blanc.violet)
                if (s.region == "IN") { Spacer(Modifier.width(4.dp)); Badge("India", Color(0xFFFF9933)) }
            }
            Text(s.address, color = Blanc.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = when {
                !live.containsKey(key) -> "Checking…"
                st == null -> "Status unavailable"
                st.online -> "Online · ${st.players}/${st.max} players" + if (st.version.isNotBlank()) " · ${st.version.take(18)}" else ""
                else -> "Offline"
            }
            Text(line, color = if (st?.online == true) Color(0xFF7BC74D) else Blanc.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (s.tags.isNotBlank()) Text(s.tags, color = Blanc.dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text("Add", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Blanc.violet).pressClickable { onAdd(s) }.padding(horizontal = 16.dp, vertical = 9.dp))
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(text, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 2.dp))
}
