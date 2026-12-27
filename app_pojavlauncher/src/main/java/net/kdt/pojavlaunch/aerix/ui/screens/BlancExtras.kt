package net.kdt.pojavlaunch.aerix.ui.screens

import net.kdt.pojavlaunch.aerix.ui.pressClickable
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.bridge.AssetType
import net.kdt.pojavlaunch.aerix.bridge.PojavInstanceBridge
import net.kdt.pojavlaunch.aerix.ui.LauncherSection
import net.kdt.pojavlaunch.instances.Instances
import java.io.File
import java.util.zip.ZipFile

private val PANEL2 = Color(0xFF1D2029)
private val EDGE2 = Color(0xFF262A36)
private val GREEN = Color(0xFF1ED760)

/** A small window for choosing which instance to launch, instead of a whole screen. */
@Composable
fun InstancePickerDialog(onDismiss: () -> Unit, navigate: (LauncherSection) -> Unit) {
    LaunchedEffect(Unit) { PojavInstanceBridge.reload() }
    val instances = PojavInstanceBridge.instances
    val selectedId = PojavInstanceBridge.selected?.id
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(380.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF16181F)).border(BorderStroke(1.dp, EDGE2), RoundedCornerShape(18.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Choose instance", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black)
            if (instances.isEmpty()) Text("No instances yet.", color = Color(0xFF8FA0B8), fontSize = 12.sp)
            LazyColumn(Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(instances, key = { it.id }) { inst ->
                    val on = inst.id == selectedId
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) Color(0xFF173626) else PANEL2)
                            .border(BorderStroke(1.dp, if (on) GREEN else EDGE2), RoundedCornerShape(12.dp))
                            .pressClickable { PojavInstanceBridge.select(inst); onDismiss() }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(EDGE2), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.aerix_ic_extension_outlined), null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(inst.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(inst.versionId, color = Color(0xFF8FA0B8), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (on) Text("SELECTED", color = GREEN, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(Brush.verticalGradient(listOf(Color(0xFF26E57A), Color(0xFF14B85A))))
                        .pressClickable { onDismiss(); navigate(LauncherSection.CREATE_INSTANCE) },
                    contentAlignment = Alignment.Center
                ) { Text("CREATE NEW", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black) }
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(EDGE2)
                        .pressClickable { onDismiss(); navigate(LauncherSection.LIBRARY) },
                    contentAlignment = Alignment.Center
                ) { Text("MANAGE", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black) }
            }
        }
    }
}

private class ModEntry(val file: File, val enabled: Boolean, val title: String, val version: String?, val sizeKb: Long)

private fun readMods(dir: File, withMeta: Boolean): List<ModEntry> {
    val files = dir.listFiles()?.filter { it.isFile } ?: return emptyList()
    return files.sortedBy { it.name.lowercase() }.map { f ->
        val enabled = !f.name.endsWith(".disabled")
        val base = f.name.removeSuffix(".disabled")
        var title = base.removeSuffix(".jar").removeSuffix(".zip")
        var version: String? = null
        if (withMeta && base.endsWith(".jar")) {
            runCatching {
                ZipFile(f).use { z ->
                    val e = z.getEntry("fabric.mod.json") ?: z.getEntry("quilt.mod.json")
                    if (e != null) {
                        val j = org.json.JSONObject(z.getInputStream(e).bufferedReader().readText())
                        j.optString("name").takeIf { it.isNotBlank() }?.let { title = it }
                        j.optString("version").takeIf { it.isNotBlank() }?.let { version = it }
                    }
                }
            }
        }
        ModEntry(f, enabled, title, version, f.length() / 1024)
    }
}

/** Mods, resource packs and shaders of the selected instance: turn on or off, or delete. */
@Composable
fun ModManagerScreen(activity: FragmentActivity, navigate: (LauncherSection) -> Unit) {
    val ctx = LocalContext.current
    val selected = PojavInstanceBridge.selected
    var tab by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<ModEntry>>(emptyList()) }
    var askDelete by remember { mutableStateOf<ModEntry?>(null) }
    val folder = remember(selected?.id) { runCatching { Instances.loadSelectedInstance()?.gameDirectory }.getOrNull() }
    val names = listOf("MODS" to "mods", "RESOURCE PACKS" to "resourcepacks", "SHADERS" to "shaderpacks")
    LaunchedEffect(tab, refresh, folder) {
        items = withContext(Dispatchers.IO) { if (folder == null) emptyList() else readMods(File(folder, names[tab].second), tab == 0) }
    }
    Column(Modifier.fillMaxSize().padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("My " + names[tab].first.lowercase().replaceFirstChar { it.uppercase() }, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text((selected?.name ?: "No instance") + " · " + items.size + " files", color = Color(0xFF8FA0B8), fontSize = 11.sp)
            }
            Box(
                Modifier.height(40.dp).clip(RoundedCornerShape(10.dp)).background(Brush.verticalGradient(listOf(Color(0xFF26E57A), Color(0xFF14B85A))))
                    .pressClickable {
                        val kind = when (tab) { 0 -> AssetType.MOD; 1 -> AssetType.RESOURCE_PACK; else -> AssetType.SHADER_PACK }
                        net.kdt.pojavlaunch.aerix.ui.BlancNav.kind = kind
                        AerixDownloadRequest.open(kind, navigate)
                    }.padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) { Text("+ BROWSE", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            names.forEachIndexed { i, (label, _) ->
                Text(
                    label, color = if (tab == i) Color.White else Color(0xFFB6BBC9), fontSize = 11.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (tab == i) Color(0xFF173626) else PANEL2)
                        .border(BorderStroke(1.dp, if (tab == i) GREEN else EDGE2), RoundedCornerShape(50))
                        .pressClickable { tab = i }.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
        if (items.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("Nothing installed yet. Install something from BROWSE.", color = Color(0xFF8FA0B8), fontSize = 13.sp)
            }
        } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.file.absolutePath }) { m ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(PANEL2).border(BorderStroke(1.dp, EDGE2), RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(EDGE2), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.aerix_ic_extension_outlined), null, tint = if (m.enabled) GREEN else Color(0xFF6B7280), modifier = Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(m.title, color = if (m.enabled) Color.White else Color(0xFF8FA0B8), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text((m.version?.let { "v$it · " } ?: "") + m.sizeKb + " KB", color = Color(0xFF8FA0B8), fontSize = 10.sp)
                    }
                    if (tab == 0) {
                        Text(if (m.enabled) "Enabled" else "Disabled", color = Color(0xFFB6BBC9), fontSize = 10.sp)
                        Switch(checked = m.enabled, onCheckedChange = {
                            val target = if (m.enabled) File(m.file.parentFile, m.file.name + ".disabled") else File(m.file.parentFile, m.file.name.removeSuffix(".disabled"))
                            if (!m.file.renameTo(target)) Toast.makeText(ctx, "Could not change it", Toast.LENGTH_SHORT).show()
                            refresh++
                        })
                    }
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF3A1D22)).pressClickable { askDelete = m },
                        contentAlignment = Alignment.Center
                    ) { Icon(painterResource(R.drawable.aerix_ic_delete_outlined), null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(20.dp)) }
                }
            }
        }
    }
    askDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { askDelete = null },
            title = { Text("Delete?") },
            text = { Text("Delete " + m.title + "?") },
            confirmButton = { TextButton(onClick = { m.file.delete(); askDelete = null; refresh++ }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { askDelete = null }) { Text("Cancel") } }
        )
    }
}


/** A version as a banner card, the way OneClient shows them: artwork, big version name, loader chip. */
@Composable
internal fun BannerVersionCard(versionId: String, selected: Boolean, loaderLabel: String, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val bannerId = remember(versionId) {
        val r = ctx.resources
        val mc = Regex("""\d+(\.\d+)+""").find(versionId)?.value ?: versionId
        val under = mc.replace('.', '_')
        val parts = mc.split('.')
        val majorMinor = if (parts.size >= 2) parts[0] + "_" + parts[1] else under
        var id = r.getIdentifier("banner_$under", "drawable", ctx.packageName)
        if (id == 0) id = r.getIdentifier("banner_$majorMinor", "drawable", ctx.packageName)
        if (id == 0) id = r.getIdentifier("banner_default", "drawable", ctx.packageName)
        id
    }
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.fillMaxWidth().height(120.dp).clip(shape).background(PANEL2)
            .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) GREEN else EDGE2), shape)
            .pressClickable(onClick = onClick)
    ) {
        if (bannerId != 0) Image(
            painter = painterResource(bannerId), contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x33000000), Color(0xCC0B0D14)))))
        Text(
            loaderLabel, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(50)).background(Color(0xAA1D2029)).padding(horizontal = 10.dp, vertical = 3.dp)
        )
        if (selected) Text(
            "SELECTED", color = Color(0xFF04210F), fontSize = 9.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).clip(RoundedCornerShape(50)).background(GREEN).padding(horizontal = 10.dp, vertical = 3.dp)
        )
        Text(
            "Version $versionId", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
        )
    }
}
