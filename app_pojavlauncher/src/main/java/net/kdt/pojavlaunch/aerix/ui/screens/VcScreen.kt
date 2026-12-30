package net.kdt.pojavlaunch.aerix.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.launch
import net.kdt.pojavlaunch.aerix.bridge.PojavAccountBridge
import net.kdt.pojavlaunch.aerix.ui.pressClickable
import net.kdt.pojavlaunch.aerix.vc.VcApi
import net.kdt.pojavlaunch.aerix.vc.VcGroup
import net.kdt.pojavlaunch.aerix.vc.VcRoom
import net.kdt.pojavlaunch.aerix.vc.VcSession

private fun playerName(): String = PojavAccountBridge.current?.username?.takeIf { it.isNotBlank() } ?: "Player"
private fun toast(c: Context, m: String) = Toast.makeText(c, m, Toast.LENGTH_LONG).show()

@Composable
private fun Chip(text: String, on: Boolean = false, onClick: () -> Unit) {
    Text(text, color = if (on) Color.White else Blanc.dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Blanc.violet else Blanc.card).pressClickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp))
}

@Composable
private fun TextDialog(title: String, fields: List<String>, action: String, onDismiss: () -> Unit, onOk: (List<String>) -> Unit) {
    val values = remember { mutableStateListOf(*Array(fields.size) { "" }) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { fields.forEachIndexed { i, f -> OutlinedTextField(values[i], { values[i] = it }, label = { Text(f) }, singleLine = true) } } },
        confirmButton = { TextButton(onClick = { if (values[0].isNotBlank()) onOk(values.toList()) }) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun VcScreen(activity: FragmentActivity) {
    if (VcSession.info != null) { VcRoomPane(onLeave = {}); return }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf("Public") }
    var groups by remember { mutableStateOf<List<VcGroup>>(emptyList()) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var rooms by remember { mutableStateOf<List<VcRoom>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<VcRoom?>(null) }

    fun reload() {
        scope.launch {
            busy = true; err = null
            runCatching {
                groups = VcApi.groups(VcApi.myGroupCodes(ctx))
                rooms = VcApi.list(if (tab == "Groups") group else null)
            }.onFailure { err = it.message; rooms = emptyList() }
            busy = false
        }
    }
    LaunchedEffect(tab, group) { if (tab == "Public" || group != null) reload() else { runCatching { groups = VcApi.groups(VcApi.myGroupCodes(ctx)) }; rooms = emptyList() } }

    val audioPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val r = pending; pending = null
        if (r != null) scope.launch { VcSession.join(ctx, r, playerName(), ok) }
    }
    fun enter(r: VcRoom) {
        pending = r
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { pending = null; scope.launch { VcSession.join(ctx, r, playerName(), true) } }
        else audioPerm.launch(Manifest.permission.RECORD_AUDIO)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Voice", color = Blanc.ivory, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Chip("Public", tab == "Public") { tab = "Public" }
            Spacer(Modifier.width(8.dp))
            Chip("Groups", tab == "Groups") { tab = "Groups" }
        }
        Text("Talk, video call and share your screen. Joining uses your offline account name: ${playerName()}.", color = Blanc.dim, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        if (tab == "Groups") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups, key = { it.code }) { g -> Chip(g.name, group == g.code) { group = g.code } }
                item { Chip("+ New group") { dialog = "group" } }
                item { Chip("Join with code") { dialog = "join" } }
            }
            val g = groups.firstOrNull { it.code == group }
            if (g != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Invite code: ${g.code}", color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(Modifier.width(10.dp))
                    Text("Copy", color = Blanc.violet, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.pressClickable {
                        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Blanc group", g.code)); toast(ctx, "Code copied. Friends use Join with code.")
                    })
                    Spacer(Modifier.width(10.dp))
                    Text("Leave group", color = Blanc.dim, fontSize = 12.sp, modifier = Modifier.pressClickable { VcApi.removeGroupCode(ctx, g.code); group = null; reload() })
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Blanc.violet)
        err?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp)) }
        if (tab == "Public" || group != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (tab == "Public") "Public rooms" else "Group rooms", color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Chip("+ Create VC") { dialog = "room" }
            }
            Spacer(Modifier.height(8.dp))
            if (!busy && err == null && rooms.isEmpty()) Text("No rooms yet. Create the first one.", color = Blanc.dim, fontSize = 12.sp)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(rooms, key = { it.id }) { r ->
                    Column(Modifier.width(170.dp).clip(RoundedCornerShape(14.dp)).background(Blanc.card).pressClickable { enter(r) }.padding(12.dp)) {
                        Text("🔊 " + r.title, color = Blanc.ivory, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.topic.ifBlank { "Open voice room" }, color = Blanc.dim, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        Text("by " + r.owner.ifBlank { "Player" }, color = Blanc.dim, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
                        Text("Join", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(50)).background(Blanc.violet).padding(horizontal = 16.dp, vertical = 6.dp))
                    }
                }
            }
        } else Text("Pick a group above, create one, or join a friend's group with its code.", color = Blanc.dim, fontSize = 12.sp)
    }

    when (dialog) {
        "room" -> TextDialog("Create voice room", listOf("Room name", "Topic (optional)"), "Create", { dialog = "" }) { v ->
            dialog = ""
            scope.launch { runCatching { VcApi.create(ctx, v[0], v[1], "vc", playerName(), if (tab == "Groups") group else null) }.onSuccess { reload(); enter(it) }.onFailure { toast(ctx, it.message ?: "Failed") } }
        }
        "group" -> TextDialog("Create group", listOf("Group name"), "Create", { dialog = "" }) { v ->
            dialog = ""
            scope.launch { runCatching { VcApi.createGroup(ctx, v[0]) }.onSuccess { group = it.code; toast(ctx, "Invite code: ${it.code}"); reload() }.onFailure { toast(ctx, it.message ?: "Failed") } }
        }
        "join" -> TextDialog("Join group", listOf("Invite code"), "Join", { dialog = "" }) { v ->
            dialog = ""
            scope.launch {
                runCatching { VcApi.groups(listOf(v[0].trim())).firstOrNull() ?: error("Group not found.") }
                    .onSuccess { VcApi.addGroupCode(ctx, it.code); group = it.code; reload() }.onFailure { toast(ctx, it.message ?: "Failed") }
            }
        }
    }
}

@Composable
private fun VideoView(track: VideoTrack?) {
    val room = VcSession.room ?: return
    val ctx = LocalContext.current
    val renderer = remember(room) { TextureViewRenderer(ctx).also { room.initVideoRenderer(it) } }
    DisposableEffect(track, renderer) { track?.addRenderer(renderer); onDispose { track?.removeRenderer(renderer) } }
    AndroidView(factory = { renderer }, modifier = Modifier.fillMaxSize())
}

@Composable
private fun Tile(p: Participant, big: Boolean) {
    VcSession.tick
    val screen = p.getTrackPublication(Track.Source.SCREEN_SHARE)?.track as? VideoTrack
    val cam = p.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
    val video = screen ?: cam
    val mic = p.getTrackPublication(Track.Source.MICROPHONE).let { it != null && !it.muted }
    val name = p.name?.takeIf { it.isNotBlank() } ?: "Player"
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(Blanc.card)
        .border(BorderStroke(if (p.isSpeaking) 3.dp else 0.dp, Color(0xFF7BC74D)), RoundedCornerShape(14.dp))) {
        if (video != null) VideoView(video)
        else Text(name.take(1).uppercase(), color = Blanc.violet, fontSize = if (big) 56.sp else 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
        Text((if (screen != null) "🖥 " else "") + name + if (!mic) "  🔇" else "", color = Color.White, fontSize = 11.sp, maxLines = 1,
            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

/** The call view: participant tiles, mic / camera / screen share, leave, and owner settings. */
@Composable
fun VcRoomPane(onLeave: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val info = VcSession.info ?: return
    val tick = VcSession.tick
    var settings by remember { mutableStateOf(false) }
    val live = info.kind == "live"
    val room = VcSession.room

    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) VcSession.setMic(true) }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) VcSession.setCam(true) }
    val screenReq = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode == android.app.Activity.RESULT_OK && d != null) VcSession.setScreen(ctx, true, d)
    }
    fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text((if (live) "🔴 " else "🔊 ") + info.title, color = Blanc.ivory, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (info.topic.isNotBlank()) Text(info.topic, color = Blanc.dim, fontSize = 12.sp, maxLines = 1)
            }
            if (VcSession.isOwner) Chip("Settings") { settings = true }
        }
        Spacer(Modifier.height(8.dp))
        if (!VcSession.connected) {
            Text(VcSession.status.ifBlank { "Connecting…" }, color = if (VcSession.status.isNotBlank() && VcSession.status != "Connecting…") Color(0xFFFF8A80) else Blanc.dim, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Chip("Back") { VcSession.leave(ctx); onLeave() }
        } else if (room != null) {
            val people: List<Participant> = listOf<Participant>(room.localParticipant) + room.remoteParticipants.values
            val shown = if (live) people.sortedByDescending { it.getTrackPublication(Track.Source.CAMERA) != null || it.getTrackPublication(Track.Source.SCREEN_SHARE) != null } else people
            if (live && shown.size == 1 && !VcSession.canPublish) Text("Waiting for the host to start…", color = Blanc.dim, fontSize = 12.sp)
            LazyVerticalGrid(GridCells.Adaptive(if (live) 320.dp else 170.dp), Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(shown.take(if (live) 6 else 30), key = { it.sid?.value ?: it.identity?.value ?: it.hashCode() }) { p -> Tile(p, live) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (VcSession.canPublish) {
                    val mic = VcSession.micOn(); val cam = VcSession.camOn(); val scr = VcSession.screenOn()
                    Chip(if (mic) "🎙 Mute" else "🔇 Unmute", mic) { if (has(Manifest.permission.RECORD_AUDIO)) VcSession.setMic(!mic) else micPerm.launch(Manifest.permission.RECORD_AUDIO) }
                    Chip(if (cam) "📷 Camera off" else "📷 Camera", cam) { if (cam) VcSession.setCam(false) else if (has(Manifest.permission.CAMERA)) VcSession.setCam(true) else camPerm.launch(Manifest.permission.CAMERA) }
                    Chip(if (scr) "🖥 Stop sharing" else "🖥 Share screen", scr) {
                        if (scr) VcSession.setScreen(ctx, false, null)
                        else screenReq.launch((ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).createScreenCaptureIntent())
                    }
                }
                Text("Leave", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFE53935)).pressClickable { VcSession.leave(ctx); onLeave() }.padding(horizontal = 16.dp, vertical = 7.dp))
                Text("${shown.size} here", color = Blanc.dim, fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (settings) {
        val title = remember { mutableStateOf(info.title) }; val topic = remember { mutableStateOf(info.topic) }
        AlertDialog(onDismissRequest = { settings = false }, title = { Text("Room settings") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title.value, { title.value = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(topic.value, { topic.value = it }, label = { Text("Topic") }, singleLine = true)
                Text("Delete room", color = Color(0xFFFF8A80), fontWeight = FontWeight.Bold, modifier = Modifier.pressClickable {
                    settings = false; scope.launch { runCatching { VcApi.delete(ctx, info.id) }; VcSession.leave(ctx); onLeave() }
                }.padding(vertical = 6.dp))
            } },
            confirmButton = { TextButton(onClick = { settings = false; scope.launch { runCatching { VcApi.update(ctx, info.id, title.value, topic.value) }.onSuccess { toast(ctx, "Saved. Others see the new name next time they open the list.") } } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { settings = false }) { Text("Close") } })
    }
}
