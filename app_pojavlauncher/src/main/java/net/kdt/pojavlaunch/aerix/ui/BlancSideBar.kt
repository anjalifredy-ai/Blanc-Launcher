package net.kdt.pojavlaunch.aerix.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.bridge.AssetType
import net.kdt.pojavlaunch.aerix.bridge.PojavInstanceBridge
import net.kdt.pojavlaunch.aerix.ui.screens.AerixDownloadRequest
import net.kdt.pojavlaunch.aerix.ui.screens.Blanc

/** Which content tab Discover was opened on, so the sidebar can highlight Mods / Packs / Shaders separately. */
object BlancNav {
    var kind by mutableStateOf(AssetType.MOD)
}

private class Entry(val label: String, val icon: Int, val selected: (LauncherSection) -> Boolean, val go: ((LauncherSection) -> Unit) -> Unit)

/**
 * Blanc sidebar: logo block, labelled entries, status footer. Collapses to icons only on narrow screens.
 */
@Composable
fun BlancSideBar(
    section: LauncherSection,
    compact: Boolean,
    onNavigate: (LauncherSection) -> Unit,
    modifier: Modifier = Modifier
) {
    fun discover(kind: AssetType): (LauncherSection) -> Boolean = { it == LauncherSection.DISCOVER && BlancNav.kind == kind }
    val entries = listOf(
        Entry("Home", R.drawable.aerix_ic_home_filled, { it == LauncherSection.HOME }) { it(LauncherSection.HOME) },
        Entry("Versions", R.drawable.aerix_ic_dashboard_filled, {
            it == LauncherSection.VERSIONS || it == LauncherSection.LIBRARY || it == LauncherSection.CREATE_INSTANCE || it == LauncherSection.INSTANCE_EDITOR ||
                it == LauncherSection.INSTANCE_SELECTOR || it == LauncherSection.CONTENT
        }) { it(LauncherSection.VERSIONS) },
        Entry("Mods", R.drawable.aerix_ic_extension_outlined, discover(AssetType.MOD)) { nav -> BlancNav.kind = AssetType.MOD; AerixDownloadRequest.open(AssetType.MOD, nav) },
        Entry("Resource Packs", R.drawable.aerix_ic_format_paint_outlined, discover(AssetType.RESOURCE_PACK)) { nav -> BlancNav.kind = AssetType.RESOURCE_PACK; AerixDownloadRequest.open(AssetType.RESOURCE_PACK, nav) },
        Entry("Shaders", R.drawable.aerix_ic_lightbulb, discover(AssetType.SHADER_PACK)) { nav -> BlancNav.kind = AssetType.SHADER_PACK; AerixDownloadRequest.open(AssetType.SHADER_PACK, nav) },
        Entry("Wardrobe", R.drawable.aerix_ic_person_outlined, { it == LauncherSection.WARDROBE }) { it(LauncherSection.WARDROBE) },
        Entry("Multiplayer", R.drawable.aerix_ic_group_outlined, { it == LauncherSection.MULTIPLAYER }) { it(LauncherSection.MULTIPLAYER) },
        Entry("Realms", R.drawable.aerix_ic_public, { it == LauncherSection.REALMS }) { it(LauncherSection.REALMS) },
        Entry("Cloud", R.drawable.aerix_ic_public, { it == LauncherSection.CLOUD }) { it(LauncherSection.CLOUD) },
        Entry("Hosting", R.drawable.aerix_ic_terminal_outlined, { it == LauncherSection.HOST }) { it(LauncherSection.HOST) },
        Entry("Voice", R.drawable.aerix_ic_group_outlined, { it == LauncherSection.VOICE }) { it(LauncherSection.VOICE) },
        Entry("Feed", R.drawable.aerix_ic_play_arrow_filled, { it == LauncherSection.FEED }) { it(LauncherSection.FEED) },
        Entry("Browse", R.drawable.aerix_ic_search, { it == LauncherSection.BROWSE }) { it(LauncherSection.BROWSE) },
        Entry("Music", R.drawable.aerix_ic_play_arrow_filled, { it == LauncherSection.MUSIC }) { it(LauncherSection.MUSIC) },
        Entry("Servers", R.drawable.aerix_ic_public, { it == LauncherSection.SERVERS }) { it(LauncherSection.SERVERS) },
        Entry("Accounts", R.drawable.aerix_ic_person_outlined, {
            it == LauncherSection.ACCOUNTS || it == LauncherSection.ADD_ACCOUNT || it == LauncherSection.OFFLINE_ACCOUNT
        }) { it(LauncherSection.ACCOUNTS) },
        Entry("Settings", R.drawable.aerix_ic_settings_filled, {
            it == LauncherSection.SETTINGS || it == LauncherSection.ABOUT || it == LauncherSection.LOGS
        }) { it(LauncherSection.SETTINGS) }
    )
    val width: Dp = if (compact) 62.dp else 74.dp
    val shape = RoundedCornerShape(30.dp)
    val ready = PojavInstanceBridge.selected != null

    Column(
        modifier = modifier
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp)
            .width(width)
            .fillMaxHeight()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF1A1233), Color(0xFF0F0A22))))
            .border(BorderStroke(1.dp, Blanc.line), shape)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Brand
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(Blanc.hero).border(BorderStroke(1.dp, Color(0x55FFFFFF)), CircleShape),
            contentAlignment = Alignment.Center
        ) { Text("B", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black) }
        Spacer(Modifier.height(14.dp))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            entries.forEach { e ->
                val on = e.selected(section)
                Box(
                    Modifier.size(46.dp)
                        .then(if (on) Modifier.shadow(14.dp, CircleShape, ambientColor = Blanc.violet, spotColor = Blanc.violet) else Modifier)
                        .clip(CircleShape)
                        .then(if (on) Modifier.background(Blanc.hero).border(BorderStroke(1.dp, Color(0x66FFFFFF)), CircleShape) else Modifier.background(Color(0x0DFFFFFF)))
                        .pressClickable(role = Role.Tab) { e.go(onNavigate) }
                        .semantics { contentDescription = e.label },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(e.icon), e.label, tint = if (on) Color.White else Blanc.dim, modifier = Modifier.size(22.dp))
                }
            }
        }
        // Status dot
        Spacer(Modifier.height(10.dp))
        Box(Modifier.size(9.dp).clip(CircleShape).background(if (ready) Color(0xFF3DDC84) else Color(0xFFFFB86B)))
    }
}
