package net.kdt.pojavlaunch.aerix.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.aerix.worldshare.VoxelPortPolicy
import net.kdt.pojavlaunch.aerix.worldshare.VoxelPortTunnel
import java.io.File

/** Latest VoxelPort address in the game log, or null. */
private fun readVoxelPort(file: File): String? {
    if (!file.isFile) return null
    val text = java.io.RandomAccessFile(file, "r").use { raf ->
        val start = (raf.length() - 300_000L).coerceAtLeast(0L)
        raf.seek(start)
        val bytes = ByteArray((raf.length() - start).toInt()); raf.readFully(bytes); String(bytes, Charsets.UTF_8)
    }
    return text.lineSequence().mapNotNull { VoxelPortPolicy.addressEvent(it) }.lastOrNull()
}

@Composable
internal fun VoxelPortCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sub by remember { mutableStateOf(VoxelPortTunnel.subdomain(context)) }
    var token by remember { mutableStateOf(VoxelPortTunnel.token(context)) }
    var address by remember { mutableStateOf(VoxelPortTunnel.lastAddress(context)) }
    var status by remember { mutableStateOf("") }

    fun updateDns() {
        val name = VoxelPortPolicy.subdomain(sub)
        val key = token.trim()
        if (name == null || key.isEmpty()) { status = "Enter your DuckDNS subdomain and token."; return }
        sub = name
        VoxelPortTunnel.save(context, name, key)
        val host = if (address.isEmpty()) VoxelPortTunnel.DEFAULT_HOST else address.substringBeforeLast(':')
        status = "Updating DuckDNS..."
        scope.launch {
            status = withContext(Dispatchers.IO) {
                runCatching { VoxelPortTunnel.updateDns(name, key, host) }
                    .fold({ "$name.duckdns.org now points to $host" }, { it.message ?: "DuckDNS update failed." })
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            val found = withContext(Dispatchers.IO) {
                runCatching { readVoxelPort(File(Tools.DIR_GAME_HOME, "latestlog.txt")) }.getOrNull()
            }
            if (found != null && found != address) {
                address = found
                VoxelPortTunnel.rememberAddress(context, found)
                if (VoxelPortTunnel.subdomain(context).isNotEmpty()) updateDns()
            }
            delay(2000)
        }
    }

    Card(Modifier.fillMaxWidth(), "VOXELPORT (INDIA RELAY)") {
        Text(
            "Fabric 26.1 to 26.3. In game: Open to LAN, then pause and tap \"Open to VoxelPort\". Friends need no mod.",
            color = Blanc.dim, fontSize = 11.sp
        )
        val custom = VoxelPortTunnel.customAddress(VoxelPortTunnel.subdomain(context), address)
        listOfNotNull(custom, address.ifEmpty { null }).forEach { value ->
            Text(value, color = Blanc.ivory, fontSize = 18.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.clickable {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Address", value))
                    Toast.makeText(context, "Address copied", Toast.LENGTH_SHORT).show()
                })
        }
        if (address.isNotEmpty()) Text("Last address seen. It works only while your world is shared.", color = Blanc.dim, fontSize = 11.sp)
        OutlinedTextField(sub, { sub = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("DuckDNS subdomain") })
        OutlinedTextField(token, { token = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text("DuckDNS token") }, visualTransformation = PasswordVisualTransformation())
        Pill("SAVE & SET DNS", true) { updateDns() }
        if (status.isNotEmpty()) Text(status, color = Blanc.amber, fontSize = 11.sp)
    }
}
