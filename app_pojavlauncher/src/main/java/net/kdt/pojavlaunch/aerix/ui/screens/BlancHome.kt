package net.kdt.pojavlaunch.aerix.ui.screens

import androidx.compose.animation.core.animateFloat
import net.kdt.pojavlaunch.aerix.ui.pressClickable
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.aerix.bridge.AssetType
import net.kdt.pojavlaunch.aerix.bridge.GameDownloadTarget
import net.kdt.pojavlaunch.aerix.bridge.PojavAccountBridge
import net.kdt.pojavlaunch.aerix.bridge.PojavInstanceBridge
import net.kdt.pojavlaunch.aerix.bridge.PojavLaunchBridge
import net.kdt.pojavlaunch.aerix.components.AerixImageWell
import net.kdt.pojavlaunch.aerix.components.AerixSkinPreview3D
import net.kdt.pojavlaunch.aerix.ui.BlancNav
import net.kdt.pojavlaunch.aerix.ui.LauncherSection

/** Blanc palette: deep purple-black surfaces, one violet accent. */
internal object Blanc {
    val ink = Color(0xFF121315)
    val card = Color(0xFF1F2124)
    val cardHi = Color(0xFF2B2D31)
    val line = Color(0x334CAF50)
    val ivory = Color(0xFFF4F4EF)
    val dim = Color(0xFFA9AA9F)
    val violet = Color(0xFF4CAF50)
    val rose = Color(0xFF9B6B43)
    val amber = Color(0xFFF2C14E)
    val hero = Brush.linearGradient(listOf(Color(0xFF2E7D32), Color(0xFF4CAF50), Color(0xFF7BC74D)))
}

private fun loaderOf(versionId: String): String {
    val v = versionId.lowercase()
    return when {
        "neoforge" in v -> "NeoForge"
        "forge" in v -> "Forge"
        "fabric" in v -> "Fabric"
        "quilt" in v -> "Quilt"
        "optifine" in v -> "OptiFine"
        else -> "Vanilla"
    }
}

private fun mcOf(versionId: String): String = GameDownloadTarget.minecraftVersionIn(versionId) ?: versionId

@Composable
fun BlancHome(activity: FragmentActivity, navigate: (LauncherSection) -> Unit, editionSwitch: @Composable () -> Unit = {}) {
    LaunchedEffect(Unit) { PojavAccountBridge.ensureLoaded() }
    val selected = PojavInstanceBridge.selected
    val account = PojavAccountBridge.current
    val play: () -> Unit = { PojavLaunchBridge.play(activity) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val mc = if (selected != null) mcOf(selected.versionId) else ""
    val mcFont = androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(R.font.minecraft_ten))

    val bg = BG
    val panel = PANEL
    val edge = EDGE
    var showPicker by remember { mutableStateOf(false) }
    if (showPicker) InstancePickerDialog(onDismiss = { showPicker = false }, navigate = navigate)

    fun openKind(kind: net.kdt.pojavlaunch.aerix.bridge.AssetType) {
        net.kdt.pojavlaunch.aerix.ui.BlancNav.kind = kind
        AerixDownloadRequest.open(kind, navigate)
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(end = 12.dp)) {
    val heroH = (maxHeight - 76.dp).coerceAtLeast(170.dp)
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ---- hero ----
        val heroShape = RoundedCornerShape(14.dp)
        Box(Modifier.fillMaxWidth().height(heroH).clip(heroShape).border(BorderStroke(2.dp, edge), heroShape)) {
            Image(
                painter = androidx.compose.ui.res.painterResource(R.drawable.blanc_home_bg), contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
            val uiPrefs = ctx.getSharedPreferences("blanc_ui", android.content.Context.MODE_PRIVATE)
            var showPlayer by remember { mutableStateOf(uiPrefs.getBoolean("show_player", true)) }
            if (showPlayer && account != null) {
                AerixSkinPreview3D(
                    account = account, interactionEnabled = true, autoRotate = true, autoRotateSpeed = 1.4f, useClientCape = true,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 24.dp).height(heroH - 40.dp).width(150.dp)
                )
            }
            Row(
                Modifier.align(Alignment.TopEnd).padding(8.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000))
                    .pressClickable { showPlayer = !showPlayer; uiPrefs.edit().putBoolean("show_player", showPlayer).apply() }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) { Text(if (showPlayer) "Hide player" else "Show player", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }

            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                val btn = RoundedCornerShape(10.dp)
                val breathe = androidx.compose.animation.core.rememberInfiniteTransition(label = "playGlow")
                val glow by breathe.animateFloat(
                    initialValue = 4f, targetValue = 18f,
                    animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                        androidx.compose.animation.core.tween(1600, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                        androidx.compose.animation.core.RepeatMode.Reverse
                    ),
                    label = "glow"
                )
                Row(
                    Modifier.width(280.dp).height(62.dp)
                        .shadow(glow.dp, btn, ambientColor = Color(0xFF26E57A), spotColor = Color(0xFF26E57A))
                        .clip(btn)
                        .background(Brush.verticalGradient(listOf(Color(0xFF26E57A), Color(0xFF14B85A))))
                        .border(BorderStroke(1.dp, Color(0x8890FFB8)), btn)
                        .pressClickable(role = Role.Button) { if (selected != null) play() else navigate(LauncherSection.CREATE_INSTANCE) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (selected != null) "LAUNCH " + mc else "CREATE PROFILE", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black,
                            fontFamily = mcFont, maxLines = 1,
                            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x88000000), androidx.compose.ui.geometry.Offset(2f, 2f), 2f))
                        )
                        Text(
                            if (selected != null) selected.name + " · " + loaderOf(selected.versionId) else "Tap to set up", color = Color(0xE6FFFFFF),
                            fontSize = 10.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 1
                        )
                    }
                    Box(
                        Modifier.fillMaxHeight().width(40.dp).pressClickable(role = Role.Button) { showPicker = true },
                        contentAlignment = Alignment.Center
                    ) { Chevron(0, Color.White, 18.dp) }
                }
                Spacer(Modifier.height(8.dp))
                if (net.kdt.pojavlaunch.aerix.rust.RustEdition.status.isNotEmpty())
                    Text(net.kdt.pojavlaunch.aerix.rust.RustEdition.status, color = Color.White, fontSize = 10.sp)
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Color(0xCC111318)).border(BorderStroke(1.dp, Color(0xFFCD412B)), RoundedCornerShape(50))
                        .pressClickable { net.kdt.pojavlaunch.aerix.rust.RustEdition.open(ctx) }.padding(horizontal = 16.dp, vertical = 4.dp)
                ) { Text("Rust Edition", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
        }

        // ---- MORE + SERVERS ----
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1.4f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MORE", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
                val tiles = listOf<Triple<String, String, Pair<List<Color>, () -> Unit>>>(
                    Triple("COSMETICS", "Build your look", listOf(Color(0xFF7B2FF7), Color(0xFFF107A3)) to { navigate(LauncherSection.WARDROBE) }),
                    Triple("REALMS", "Join anytime", listOf(Color(0xFF2B5BE0), Color(0xFF38D6FF)) to { navigate(LauncherSection.REALMS) }),
                    Triple("HOSTING", "Your own server", listOf(Color(0xFF4B1FA8), Color(0xFF1ED760)) to { navigate(LauncherSection.HOST) }),
                    Triple("MULTIPLAYER", "Join with a code", listOf(Color(0xFFE0562B), Color(0xFFF2C14E)) to { navigate(LauncherSection.MULTIPLAYER) }),
                    Triple("MODS", "Browse and install", listOf(Color(0xFF0F766E), Color(0xFF5EEAD4)) to { openKind(net.kdt.pojavlaunch.aerix.bridge.AssetType.MOD) }),
                    Triple("CLOUD", "Cloud servers", listOf(Color(0xFF334155), Color(0xFF94A3B8)) to { navigate(LauncherSection.CLOUD) })
                )
                tiles.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (t, sub, cg) -> NewsTile(t, sub, cg.first, Modifier.weight(1f), cg.second) }
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("SERVERS", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                    Text("View servers", color = Color(0xFFB6BBC9), fontSize = 10.sp, modifier = Modifier.pressClickable { navigate(LauncherSection.SERVERS) })
                }
                MyServers(false, navigate)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    }
}


private val BG = Color(0xFF16181F)
private val PANEL = Color(0xFF1D2029)
private val EDGE = Color(0xFF262A36)

private fun tabOn(label: String, section: LauncherSection): Boolean = when (label) {
    "PLAY" -> section == LauncherSection.HOME
    "INSTALLATIONS" -> section == LauncherSection.VERSIONS || section == LauncherSection.LIBRARY || section == LauncherSection.INSTANCE_SELECTOR || section == LauncherSection.CREATE_INSTANCE || section == LauncherSection.INSTANCE_EDITOR
    "SKINS" -> section == LauncherSection.WARDROBE
    "MODS", "RESOURCE PACKS", "SHADERS" -> section == LauncherSection.DISCOVER && net.kdt.pojavlaunch.aerix.ui.BlancNav.kind == when (label) {
        "MODS" -> net.kdt.pojavlaunch.aerix.bridge.AssetType.MOD
        "RESOURCE PACKS" -> net.kdt.pojavlaunch.aerix.bridge.AssetType.RESOURCE_PACK
        else -> net.kdt.pojavlaunch.aerix.bridge.AssetType.SHADER_PACK
    }
    "MY MODS" -> section == LauncherSection.MOD_MANAGER
    "MODPACKS" -> section == LauncherSection.MODPACKS
    "REALMS" -> section == LauncherSection.REALMS
    "MULTIPLAYER" -> section == LauncherSection.MULTIPLAYER
    "SERVERS" -> section == LauncherSection.SERVERS
    "HOSTING" -> section == LauncherSection.HOST
    "BROWSE" -> section == LauncherSection.BROWSE
    "FEED" -> section == LauncherSection.FEED
    "VOICE" -> section == LauncherSection.VOICE
    "MUSIC" -> section == LauncherSection.MUSIC
    "CLOUD" -> section == LauncherSection.CLOUD
    "ABOUT" -> section == LauncherSection.ABOUT
    else -> false
}

/** The left icon rail, on every screen. */
@Composable
internal fun BlancRail(section: LauncherSection, navigate: (LauncherSection) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val bg = BG; val panel = PANEL; val edge = EDGE
    fun openKind(kind: net.kdt.pojavlaunch.aerix.bridge.AssetType) {
        net.kdt.pojavlaunch.aerix.ui.BlancNav.kind = kind
        AerixDownloadRequest.open(kind, navigate)
    }
    val tabs: List<Pair<String, () -> Unit>> = listOf(
        "PLAY" to { navigate(LauncherSection.HOME) },
        "INSTALLATIONS" to { navigate(LauncherSection.VERSIONS) },
        "SKINS" to { navigate(LauncherSection.WARDROBE) },
        "MODS" to { openKind(net.kdt.pojavlaunch.aerix.bridge.AssetType.MOD) },
        "MY MODS" to { navigate(LauncherSection.MOD_MANAGER) },
        "RESOURCE PACKS" to { openKind(net.kdt.pojavlaunch.aerix.bridge.AssetType.RESOURCE_PACK) },
        "SHADERS" to { openKind(net.kdt.pojavlaunch.aerix.bridge.AssetType.SHADER_PACK) },
        "MODPACKS" to { navigate(LauncherSection.MODPACKS) },
        "REALMS" to { navigate(LauncherSection.REALMS) },
        "MULTIPLAYER" to { navigate(LauncherSection.MULTIPLAYER) },
        "SERVERS" to { navigate(LauncherSection.SERVERS) },
        "HOSTING" to { navigate(LauncherSection.HOST) },
        "BROWSE" to { navigate(LauncherSection.BROWSE) },
        "FEED" to { navigate(LauncherSection.FEED) },
        "VOICE" to { navigate(LauncherSection.VOICE) },
        "MUSIC" to { navigate(LauncherSection.MUSIC) },
        "CLOUD" to { navigate(LauncherSection.CLOUD) },
        "ABOUT" to { navigate(LauncherSection.ABOUT) }
    )


    // ---- left rail ----
    Column(
        Modifier.width(60.dp).fillMaxHeight().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.blanc_logo),
            contentDescription = "Blanc", modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
        )
        Spacer(Modifier.height(8.dp))
        val rail: List<Triple<Int, Boolean, () -> Unit>> = listOf(
            Triple(R.drawable.aerix_ic_home_filled, section == LauncherSection.HOME) { navigate(LauncherSection.HOME) },
            Triple(R.drawable.aerix_ic_extension_outlined, section == LauncherSection.DISCOVER) { openKind(net.kdt.pojavlaunch.aerix.bridge.AssetType.MOD) },
            Triple(R.drawable.aerix_ic_public, section == LauncherSection.SERVERS) { navigate(LauncherSection.SERVERS) },
            Triple(R.drawable.aerix_ic_group_outlined, section == LauncherSection.MULTIPLAYER) { navigate(LauncherSection.MULTIPLAYER) },
            Triple(R.drawable.aerix_ic_dashboard_outlined, section == LauncherSection.HOST) { navigate(LauncherSection.HOST) }
        )
        rail.forEach { (icon, on, go) ->
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(if (on) edge else Color.Transparent).pressClickable(role = Role.Button) { go() },
                contentAlignment = Alignment.Center
            ) { androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(icon), null, tint = if (on) Color.White else Color(0xFFB6BBC9), modifier = Modifier.size(24.dp)) }
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).pressClickable(role = Role.Button) { navigate(LauncherSection.SETTINGS) },
            contentAlignment = Alignment.Center
        ) { androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.aerix_ic_settings_filled), null, tint = Color(0xFFB6BBC9), modifier = Modifier.size(24.dp)) }
    }


}

/** The top bar on every screen: navigation tabs, the account banner and logs. */
@Composable
internal fun BlancTopBar(section: LauncherSection, navigate: (LauncherSection) -> Unit, modifier: Modifier = Modifier) {
    val account = PojavAccountBridge.current
    val bg = BG; val panel = PANEL; val edge = EDGE
    fun openKind(kind: net.kdt.pojavlaunch.aerix.bridge.AssetType) {
        net.kdt.pojavlaunch.aerix.ui.BlancNav.kind = kind
        AerixDownloadRequest.open(kind, navigate)
    }
    val tabs: List<Pair<String, () -> Unit>> = listOf(
        "PLAY" to { navigate(LauncherSection.HOME) },
        "INSTALLATIONS" to { navigate(LauncherSection.VERSIONS) },
        "SKINS" to { navigate(LauncherSection.WARDROBE) },
        "FEED" to { navigate(LauncherSection.FEED) },
        "VOICE" to { navigate(LauncherSection.VOICE) },
        "MUSIC" to { navigate(LauncherSection.MUSIC) },
        "BROWSE" to { navigate(LauncherSection.BROWSE) },
        "MODS" to { openKind(net.kdt.pojavlaunch.aerix.bridge.AssetType.MOD) },
        "MY MODS" to { navigate(LauncherSection.MOD_MANAGER) },
        "RESOURCE PACKS" to { openKind(net.kdt.pojavlaunch.aerix.bridge.AssetType.RESOURCE_PACK) },
        "SHADERS" to { openKind(net.kdt.pojavlaunch.aerix.bridge.AssetType.SHADER_PACK) },
        "MODPACKS" to { navigate(LauncherSection.MODPACKS) },
        "REALMS" to { navigate(LauncherSection.REALMS) },
        "MULTIPLAYER" to { navigate(LauncherSection.MULTIPLAYER) },
        "SERVERS" to { navigate(LauncherSection.SERVERS) },
        "HOSTING" to { navigate(LauncherSection.HOST) },
        "CLOUD" to { navigate(LauncherSection.CLOUD) },
        "ABOUT" to { navigate(LauncherSection.ABOUT) }
    )


    Box(modifier.fillMaxWidth().padding(end = 12.dp, top = 8.dp)) {
    // ---- top bar: navigation + account ----
    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp)).background(panel).border(BorderStroke(1.dp, edge), RoundedCornerShape(12.dp))
                .then(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { i, (label, go) ->
                val on = tabOn(label, section)
                Text(
                    label, color = if (on) Color.White else Color(0xFFB6BBC9), fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp,
                    maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).then(if (on) Modifier.background(edge) else Modifier)
                        .pressClickable(role = Role.Tab) { go() }.padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }
        }
        // Account: the player on a blue banner.
        Box(
            Modifier.width(190.dp).height(44.dp).clip(RoundedCornerShape(10.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFF2E8FE0), Color(0xFF45C0F0))))
                .border(BorderStroke(1.dp, Color(0x6693D9FF)), RoundedCornerShape(10.dp))
                .pressClickable(role = Role.Button) { navigate(LauncherSection.ACCOUNTS) }
        ) {
            AerixImageWell(image = account?.face, fallback = R.drawable.aerix_head_steve, size = 40.dp, radius = 8.dp)
            Column(Modifier.align(Alignment.CenterStart).padding(start = 50.dp)) {
                Text("Playing as", color = Color(0xCCFFFFFF), fontSize = 9.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                Text(
                    (account?.username ?: "ADD ACCOUNT").uppercase(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(panel).border(BorderStroke(1.dp, edge), RoundedCornerShape(10.dp))
                .pressClickable(role = Role.Button) { navigate(LauncherSection.LOGS) },
            contentAlignment = Alignment.Center
        ) { androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.aerix_ic_terminal_outlined), null, tint = Color.White, modifier = Modifier.size(22.dp)) }
    }


    }
}

/** Hand-drawn chevron: [dir] 0 = down, 1 = right, 2 = up. Replaces the font glyphs that looked cheap. */
@Composable
internal fun Chevron(dir: Int, tint: Color, size: androidx.compose.ui.unit.Dp = 16.dp) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val w = this.size.width
        val st = w * 0.13f
        val a = w * 0.28f
        val b = w * 0.72f
        val m = w * 0.5f
        val p = androidx.compose.ui.graphics.Path().apply {
            when (dir) {
                0 -> { moveTo(a, w * 0.38f); lineTo(m, w * 0.64f); lineTo(b, w * 0.38f) }
                1 -> { moveTo(w * 0.38f, a); lineTo(w * 0.64f, m); lineTo(w * 0.38f, b) }
                else -> { moveTo(a, w * 0.62f); lineTo(m, w * 0.36f); lineTo(b, w * 0.62f) }
            }
        }
        drawPath(p, tint, style = androidx.compose.ui.graphics.drawscope.Stroke(width = st, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

/** The picture for the loader of an instance (Fabric, Forge, Quilt, NeoForge ...). */
internal fun loaderIcon(versionId: String?): Int {
    val v = versionId.orEmpty().lowercase()
    return when {
        v.contains("neoforge") -> R.drawable.ic_neoforge
        v.contains("quilt") -> R.drawable.ic_quilt
        v.contains("legacy") && v.contains("fabric") -> R.drawable.aerix_loader_legacy_fabric
        v.contains("fabric") -> R.drawable.ic_fabric
        v.contains("forge") -> R.drawable.ic_forge
        v.contains("optifine") -> R.drawable.aerix_loader_optifine
        else -> R.drawable.aerix_loader_vanilla
    }
}

@Composable
private fun Hero(
    selected: net.kdt.pojavlaunch.aerix.bridge.AerixInstance?,
    account: net.kdt.pojavlaunch.aerix.bridge.AerixAccount?,
    modifier: Modifier,
    onPlay: () -> Unit,
    editionSwitch: @Composable () -> Unit,
    onVersions: () -> Unit,
    onCreate: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier.clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF2B1470), Color(0xFF140B33), Color(0xFF0C0720))))
            .border(BorderStroke(1.dp, Blanc.line), shape)
    ) {
        Box(Modifier.align(Alignment.Center).size(320.dp).background(Brush.radialGradient(listOf(Color(0x554CAF50), Color.Transparent))))
        CaveArt(Modifier.fillMaxSize())
        Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) { editionSwitch() }
        if (account != null) {
            AerixSkinPreview3D(
                account = account,
                interactionEnabled = false,
                modifier = Modifier.align(Alignment.Center).fillMaxHeight().width(170.dp).padding(top = 34.dp, bottom = 48.dp)
            )
            Text(
                account.username, color = Blanc.ivory, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xAA121315))
                    .border(BorderStroke(1.dp, Blanc.line), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 5.dp)
            )
        }
        if (selected != null) Row(Modifier.align(Alignment.TopStart).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(loaderOf(selected.versionId)); Chip(mcOf(selected.versionId))
        }
        val pill = RoundedCornerShape(16.dp)
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).height(52.dp).widthIn(min = 230.dp, max = 330.dp)
                .shadow(16.dp, pill, ambientColor = Blanc.violet, spotColor = Blanc.violet).clip(pill).background(Blanc.hero)
                .border(BorderStroke(1.dp, Color(0x66FFFFFF)), pill),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                Modifier.weight(1f).fillMaxHeight().pressClickable(role = Role.Button) { if (selected != null) onPlay() else onCreate() },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                Text(if (selected != null) "LAUNCH GAME" else "CREATE INSTANCE", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                if (selected != null) Text(mcOf(selected.versionId) + " - " + loaderOf(selected.versionId), color = Color(0xDDFFFFFF), fontSize = 10.sp, maxLines = 1)
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Color(0x44FFFFFF)))
            Box(Modifier.width(44.dp).fillMaxHeight().pressClickable(role = Role.Button, onClick = onVersions), contentAlignment = Alignment.Center) {
                Chevron(0, Color.White, 20.dp)
            }
        }
    }
}

@Composable
private fun ProfileSlots(instances: List<net.kdt.pojavlaunch.aerix.bridge.AerixInstance>, selected: net.kdt.pojavlaunch.aerix.bridge.AerixInstance?, modifier: Modifier, onPick: (net.kdt.pojavlaunch.aerix.bridge.AerixInstance) -> Unit, onAdd: () -> Unit) {
    val shown = instances.take(3)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        shown.forEach { inst ->
            val on = inst.id == selected?.id
            val sh = RoundedCornerShape(14.dp)
            Row(
                Modifier.weight(1f).fillMaxHeight().clip(sh).background(if (on) Blanc.cardHi else Blanc.card)
                    .border(BorderStroke(1.dp, if (on) Blanc.violet else Blanc.line), sh).pressClickable { onPick(inst) }.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(inst.name, color = Blanc.ivory, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
        repeat(3 - shown.size) {
            val sh = RoundedCornerShape(14.dp)
            Row(
                Modifier.weight(1f).fillMaxHeight().clip(sh).background(Blanc.card).border(BorderStroke(1.dp, Blanc.line), sh).pressClickable(onClick = onAdd),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
            ) { Text("+  Add a Profile", color = Blanc.dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

private class PopularServer(val name: String, val address: String, val colors: List<Color>)
private val SERVER_TINTS = listOf(
    listOf(Color(0xFF6D3FF0), Color(0xFF3B1FA8)), listOf(Color(0xFF2B7BE0), Color(0xFF1B4C96)),
    listOf(Color(0xFF9B6B43), Color(0xFF3F9B3F)), listOf(Color(0xFF1FB89A), Color(0xFF0E7C6B))
)

/** The player's own saved servers, newest additions as they appear in the Servers screen. */
@Composable
private fun ColumnScope.MyServers(wide: Boolean, navigate: (LauncherSection) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val saved = remember { net.kdt.pojavlaunch.aerix.servers.SavedServers.load(ctx) }
    // Each server's own icon and player count, straight from its status ping (never bundled artwork).
    val live = remember { androidx.compose.runtime.mutableStateMapOf<String, LiveServer>() }
    LaunchedEffect(saved) {
        saved.forEach { sv ->
            launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val st = net.kdt.pojavlaunch.aerix.servers.ServerStatusClient.ping(net.kdt.pojavlaunch.aerix.servers.ServerAddress.parse(sv.address), null, 3500)
                    val icon = st.favicon?.substringAfter("base64,", "")?.takeIf { it.isNotEmpty() }?.let {
                        val b = android.util.Base64.decode(it, android.util.Base64.DEFAULT)
                        android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap()
                    }
                    live[sv.id] = LiveServer(st.online, icon)
                }
            }
        }
    }
    Text("YOUR SERVERS", color = Blanc.dim, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp, start = 2.dp))
    // Servers other Blanc players chose to list publicly (name.blanc, kept fresh by their heartbeat).
    val pub = remember { androidx.compose.runtime.mutableStateListOf<net.kdt.pojavlaunch.aerix.cloud.BlancCloud.PublicServer>() }
    LaunchedEffect(Unit) {
        val got = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { net.kdt.pojavlaunch.aerix.cloud.BlancCloud.list() }
        pub.clear(); pub.addAll(got)
    }
    Column(
        (if (wide) Modifier.weight(1f).verticalScroll(androidx.compose.foundation.rememberScrollState()) else Modifier).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (saved.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(14.dp)).background(Blanc.card).border(BorderStroke(1.dp, Blanc.line), RoundedCornerShape(14.dp))
                    .pressClickable { navigate(LauncherSection.SERVERS) },
                contentAlignment = Alignment.Center
            ) { Text("+  Add your first server", color = Blanc.dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        } else {
            saved.forEachIndexed { i, sv ->
                ServerRow(PopularServer(sv.name, sv.address, SERVER_TINTS[i % SERVER_TINTS.size]), Modifier.height(56.dp), live[sv.id]) { navigate(LauncherSection.SERVERS) }
            }
        }
        if (pub.isNotEmpty()) {
            Text("PUBLIC SERVERS", color = Blanc.dim, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp, start = 2.dp))
            pub.forEachIndexed { i, ps ->
                ServerRow(PopularServer(ps.name + ".blanc", ps.address, SERVER_TINTS[(i + 2) % SERVER_TINTS.size]), Modifier.height(56.dp), null) {
                    val cur = net.kdt.pojavlaunch.aerix.servers.SavedServers.load(ctx)
                    if (cur.none { it.address.equals(ps.address, true) }) {
                        net.kdt.pojavlaunch.aerix.servers.SavedServers.save(ctx, cur + net.kdt.pojavlaunch.aerix.servers.SavedServer(net.kdt.pojavlaunch.aerix.servers.SavedServers.newId(), ps.name + ".blanc", ps.address))
                        android.widget.Toast.makeText(ctx, "Added " + ps.name + ".blanc to your servers", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    navigate(LauncherSection.SERVERS)
                }
            }
        }
    }
}

@Composable
private fun PromoCard(title: String, sub: String, action: String, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(colors)).border(BorderStroke(1.dp, Color(0x44FFFFFF)), shape).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text(sub, color = Color(0xCCFFFFFF), fontSize = 11.sp)
        }
        Text(
            action, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0x66000000)).pressClickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

private class LiveServer(val online: Int?, val icon: androidx.compose.ui.graphics.ImageBitmap?)

@Composable
private fun ServerRow(s: PopularServer, modifier: Modifier, live: LiveServer? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(Blanc.card).border(BorderStroke(1.dp, Blanc.line), shape).pressClickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(Brush.linearGradient(s.colors)), contentAlignment = Alignment.Center) {
            if (live?.icon != null) androidx.compose.foundation.Image(live.icon, s.name, Modifier.fillMaxSize())
            else Text(s.name.take(1), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, color = Blanc.ivory, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(s.address, color = Blanc.dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (live?.online != null) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF3DDC84)))
            Spacer(Modifier.width(5.dp))
            Text("${live.online}", color = Blanc.ivory, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        } else Chevron(1, Blanc.dim, 18.dp)
    }
}

@Composable
private fun Chip(text: String) {
    Text(
        text, color = Blanc.ivory, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(CircleShape).background(Color(0x334CAF50)).padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
private fun InfoCard(modifier: Modifier = Modifier, fill: Boolean = false, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxWidth().then(if (fill) Modifier.fillMaxHeight() else Modifier).clip(shape).background(Blanc.card).border(BorderStroke(1.dp, Blanc.line), shape)
            .then(if (onClick != null) Modifier.pressClickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center
    ) { content() }
}

@Composable
private fun ProfilePicker(modifier: Modifier, fill: Boolean, current: String?, names: List<String>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        InfoCard(Modifier, fill, onClick = { if (names.isNotEmpty()) open = true }) {
            Text("Profile", color = Blanc.dim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(current ?: "No profiles", color = Blanc.ivory, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Chevron(0, Blanc.dim, 16.dp)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            names.forEachIndexed { i, n -> DropdownMenuItem(text = { Text(n) }, onClick = { open = false; onPick(i) }) }
        }
    }
}

@Composable
private fun Feature(title: String, subtitle: String, icon: Int, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxHeight().clip(shape).background(Blanc.card).border(BorderStroke(1.dp, Blanc.line), shape)
            .pressClickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(painterResource(icon), null, tint = Blanc.violet, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        Text(title, color = Blanc.ivory, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(subtitle, color = Blanc.dim, fontSize = 10.sp, maxLines = 1)
    }
}

/** Original isometric block art for the hero banner (drawn, no image assets). */
@Composable
internal fun CubeArt(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        fun cube(cx: Float, cy: Float, r: Float, a: Float) {
            val k = r * 0.87f
            val h = r * 0.5f
            val top = androidx.compose.ui.graphics.Path().apply { moveTo(cx, cy - r); lineTo(cx + k, cy - h); lineTo(cx, cy); lineTo(cx - k, cy - h); close() }
            val left = androidx.compose.ui.graphics.Path().apply { moveTo(cx - k, cy - h); lineTo(cx, cy); lineTo(cx, cy + r); lineTo(cx - k, cy + h); close() }
            val right = androidx.compose.ui.graphics.Path().apply { moveTo(cx + k, cy - h); lineTo(cx, cy); lineTo(cx, cy + r); lineTo(cx + k, cy + h); close() }
            drawPath(left, Color(0xFF4C2BB8).copy(alpha = a))
            drawPath(right, Color(0xFF2E1778).copy(alpha = a))
            drawPath(top, Color(0xFFA98BFF).copy(alpha = a))
        }
        val w = size.width
        val hh = size.height
        cube(w * 0.50f, hh * 0.28f, hh * 0.17f, 0.85f)
        cube(w * 0.78f, hh * 0.42f, hh * 0.24f, 0.95f)
        cube(w * 0.32f, hh * 0.60f, hh * 0.15f, 0.6f)
        cube(w * 0.60f, hh * 0.78f, hh * 0.20f, 0.8f)
        cube(w * 0.90f, hh * 0.82f, hh * 0.12f, 0.55f)
    }
}

@Composable
private fun NewsTile(title: String, sub: String, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier.fillMaxHeight().clip(shape).background(Brush.linearGradient(colors)).border(BorderStroke(1.dp, Color(0x44FFFFFF)), shape)
            .pressClickable(role = Role.Button, onClick = onClick)
    ) {
        CubeArt(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.5f))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            Text(sub, color = Color(0xCCFFFFFF), fontSize = 10.sp)
        }
    }
}

/** Pixel-art cave drawn in code: dark stone cells, stalactites, a lava glow and violet crystals. */
@Composable
internal fun CaveArt(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val cell = 16.dp.toPx()
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        fun h(x: Int, y: Int): Float { var n = x * 73856093 xor y * 19349663; n = n xor (n ushr 13); n *= 1274126177; return ((n ushr 8) and 0xFF) / 255f }
        for (y in 0 until rows) for (x in 0 until cols) {
            val v = h(x, y)
            val depth = y.toFloat() / rows
            val shade = 0.05f + v * 0.06f + (1f - depth) * 0.03f
            drawRect(Color(0.12f + shade, 0.08f + shade * 0.6f, 0.22f + shade * 1.4f), androidx.compose.ui.geometry.Offset(x * cell, y * cell), androidx.compose.ui.geometry.Size(cell + 0.5f, cell + 0.5f))
        }
        // stalactites hanging from the top
        for (x in 0 until cols) {
            val len = (h(x, 99) * 4.2f).toInt()
            for (y in 0..len) drawRect(Color(0xFF090417).copy(alpha = 0.9f - y * 0.12f), androidx.compose.ui.geometry.Offset(x * cell, y * cell), androidx.compose.ui.geometry.Size(cell + 0.5f, cell + 0.5f))
        }
        // lava glow column
        val gx = (cols * 0.22f).toInt()
        for (y in 0 until rows) drawRect(Color(0xFFFF9A3C).copy(alpha = 0.10f + h(gx, y) * 0.22f), androidx.compose.ui.geometry.Offset(gx * cell, y * cell), androidx.compose.ui.geometry.Size(cell * 2, cell))
        // crystals
        for (i in 0 until 14) {
            val cx = (h(i, 7) * cols).toInt(); val cy = (rows * (0.35f + h(i, 8) * 0.6f)).toInt()
            drawRect(Color(0xFF7BC74D).copy(alpha = 0.55f + h(i, 9) * 0.4f), androidx.compose.ui.geometry.Offset(cx * cell + cell * 0.25f, cy * cell + cell * 0.25f), androidx.compose.ui.geometry.Size(cell * 0.5f, cell * 0.5f))
        }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC121315))))
    }
}


/** Hero card like the reference: version banner, big title, loader chip, blurb and a green launch button. */
@Composable
private fun RefHero(
    selected: net.kdt.pojavlaunch.aerix.bridge.AerixInstance?,
    modifier: Modifier,
    onPlay: () -> Unit,
    editionSwitch: @Composable () -> Unit,
    onVersions: () -> Unit,
    onCreate: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    val mc = if (selected != null) mcOf(selected.versionId) else ""
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val bannerId = remember(mc) {
        val r = ctx.resources
        val under = mc.replace('.', '_')
        val parts = mc.split('.')
        val majorMinor = if (parts.size >= 2) parts[0] + "_" + parts[1] else under
        var id = r.getIdentifier("banner_" + under, "drawable", ctx.packageName)
        if (id == 0) id = r.getIdentifier("banner_" + majorMinor, "drawable", ctx.packageName)
        if (id == 0) id = r.getIdentifier("banner_default", "drawable", ctx.packageName)
        id
    }
    Box(modifier.clip(shape).background(Color(0xFF0C0720)).border(BorderStroke(1.dp, Blanc.line), shape)) {
        if (bannerId != 0) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(bannerId), contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        } else {
            CaveArt(Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xEE121315), Color(0x99121315), Color(0x22121315)))))
        Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) { editionSwitch() }
        Column(
            Modifier.align(Alignment.CenterStart).fillMaxWidth(0.66f).padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                if (selected != null) "Minecraft " + mc else "No instance yet",
                color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (selected != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(loaderOf(selected.versionId)); Chip(selected.name)
            }
            Text(
                if (selected != null) "Your " + loaderOf(selected.versionId) + " profile is ready. Tap launch to jump straight into the game, or switch profile from the arrow."
                else "Create a profile to pick a Minecraft version and start playing.",
                color = Color(0xCCFFFFFF), fontSize = 11.sp, lineHeight = 15.sp, maxLines = 4, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val pill = RoundedCornerShape(12.dp)
                Column(
                    Modifier.height(46.dp).widthIn(min = 170.dp).clip(pill).background(Color(0xFF6BD13A))
                        .pressClickable(role = Role.Button) { if (selected != null) onPlay() else onCreate() }.padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    Text(if (selected != null) "LAUNCH " + mc else "CREATE PROFILE", color = Color(0xFF0B1A05), fontSize = 14.sp, fontWeight = FontWeight.Black)
                    if (selected != null) Text("Ready to play", color = Color(0xAA0B1A05), fontSize = 9.sp)
                }
                Box(
                    Modifier.size(46.dp).clip(pill).background(Color(0x33FFFFFF)).border(BorderStroke(1.dp, Color(0x44FFFFFF)), pill)
                        .pressClickable(role = Role.Button, onClick = onVersions),
                    contentAlignment = Alignment.Center
                ) { Chevron(0, Color.White, 20.dp) }
            }
        }
    }
}

/** Right-hand profile card: big skin preview, name, Manage Account and Your Friends. */
@Composable
private fun RefProfile(
    account: net.kdt.pojavlaunch.aerix.bridge.AerixAccount?,
    modifier: Modifier,
    onManage: () -> Unit,
    onFriends: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier.clip(shape).background(Blanc.card).border(BorderStroke(1.dp, Blanc.line), shape).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (account != null) {
                AerixSkinPreview3D(account = account, interactionEnabled = false, modifier = Modifier.fillMaxHeight().width(150.dp))
            } else {
                AerixImageWell(image = null, fallback = R.drawable.aerix_head_steve, size = 72.dp, radius = 18.dp)
            }
        }
        val pill = RoundedCornerShape(12.dp)
        Text(
            account?.username ?: "No account", color = Blanc.ivory, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.padding(vertical = 6.dp).clip(pill).background(Color(0x334CAF50))
                .border(BorderStroke(1.dp, Color(0x884CAF50)), pill).padding(horizontal = 18.dp, vertical = 5.dp)
        )
        Box(
            Modifier.fillMaxWidth().height(34.dp).clip(pill).background(Color(0xFF3F9B3F)).pressClickable(role = Role.Button, onClick = onManage),
            contentAlignment = Alignment.Center
        ) { Text("Manage Account", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier.fillMaxWidth().height(34.dp).clip(pill).background(Color(0x22FFFFFF)).border(BorderStroke(1.dp, Blanc.line), pill)
                .pressClickable(role = Role.Button, onClick = onFriends),
            contentAlignment = Alignment.Center
        ) { Text("Your Friends", color = Blanc.ivory, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
    }
}


// ------------------------------------------------------------------ top navigation

private enum class NavGroup(val label: String, val icon: Int) {
    PLAY("Play", R.drawable.aerix_ic_home_filled),
    CONTENT("Content", R.drawable.aerix_ic_extension_outlined),
    SOCIAL("Social", R.drawable.aerix_ic_group_outlined),
    HOST("Host", R.drawable.aerix_ic_dashboard_outlined)
}

private fun groupOf(s: LauncherSection): NavGroup? = when (s) {
    LauncherSection.HOME, LauncherSection.VERSIONS, LauncherSection.LIBRARY, LauncherSection.CREATE_INSTANCE, LauncherSection.INSTANCE_EDITOR,
    LauncherSection.INSTANCE_SELECTOR, LauncherSection.CONTENT, LauncherSection.WARDROBE, LauncherSection.REALMS, LauncherSection.ABOUT -> NavGroup.PLAY
    LauncherSection.DISCOVER, LauncherSection.DOWNLOADS, LauncherSection.MODPACKS -> NavGroup.CONTENT
    LauncherSection.MULTIPLAYER, LauncherSection.SERVERS, LauncherSection.SOCIALS -> NavGroup.SOCIAL
    LauncherSection.HOST, LauncherSection.CLOUD -> NavGroup.HOST
    else -> null
}

private class Sub(val label: String, val on: (LauncherSection) -> Boolean, val go: ((LauncherSection) -> Unit) -> Unit)

/** Top navigation: account on the left, group tabs in the middle, settings on the right, sub-links in a pill underneath. */
@Composable
internal fun BlancTopNav(section: LauncherSection, onNavigate: (LauncherSection) -> Unit, modifier: Modifier = Modifier) {
    val account = PojavAccountBridge.current
    val group = groupOf(section)
    fun content(kind: net.kdt.pojavlaunch.aerix.bridge.AssetType): (LauncherSection) -> Boolean =
        { it == LauncherSection.DISCOVER && net.kdt.pojavlaunch.aerix.ui.BlancNav.kind == kind }
    fun openContent(kind: net.kdt.pojavlaunch.aerix.bridge.AssetType): ((LauncherSection) -> Unit) -> Unit =
        { nav -> net.kdt.pojavlaunch.aerix.ui.BlancNav.kind = kind; AerixDownloadRequest.open(kind, nav) }
    val subs: List<Sub> = when (group) {
        NavGroup.PLAY -> listOf(
            Sub("Play", { it == LauncherSection.HOME }) { it(LauncherSection.HOME) },
            Sub("Installations", { it != LauncherSection.HOME && it != LauncherSection.WARDROBE && it != LauncherSection.REALMS && it != LauncherSection.ABOUT }) { it(LauncherSection.VERSIONS) },
            Sub("Realms", { it == LauncherSection.REALMS }) { it(LauncherSection.REALMS) },
            Sub("Skins", { it == LauncherSection.WARDROBE }) { it(LauncherSection.WARDROBE) },
            Sub("About", { it == LauncherSection.ABOUT }) { it(LauncherSection.ABOUT) }
        )
        NavGroup.CONTENT -> listOf(
            Sub("Mods", content(net.kdt.pojavlaunch.aerix.bridge.AssetType.MOD), openContent(net.kdt.pojavlaunch.aerix.bridge.AssetType.MOD)),
            Sub("Resource Packs", content(net.kdt.pojavlaunch.aerix.bridge.AssetType.RESOURCE_PACK), openContent(net.kdt.pojavlaunch.aerix.bridge.AssetType.RESOURCE_PACK)),
            Sub("Shaders", content(net.kdt.pojavlaunch.aerix.bridge.AssetType.SHADER_PACK), openContent(net.kdt.pojavlaunch.aerix.bridge.AssetType.SHADER_PACK)),
            Sub("Modpacks", { it == LauncherSection.MODPACKS }) { it(LauncherSection.MODPACKS) }
        )
        NavGroup.SOCIAL -> listOf(
            Sub("Multiplayer", { it == LauncherSection.MULTIPLAYER }) { it(LauncherSection.MULTIPLAYER) },
            Sub("Servers", { it == LauncherSection.SERVERS }) { it(LauncherSection.SERVERS) }
        )
        NavGroup.HOST -> listOf(
            Sub("Hosting", { it == LauncherSection.HOST }) { it(LauncherSection.HOST) },
            Sub("Cloud", { it == LauncherSection.CLOUD }) { it(LauncherSection.CLOUD) }
        )
        null -> emptyList()
    }
    val firstOf: (NavGroup) -> Unit = { g ->
        when (g) {
            NavGroup.PLAY -> onNavigate(LauncherSection.HOME)
            NavGroup.CONTENT -> { net.kdt.pojavlaunch.aerix.ui.BlancNav.kind = net.kdt.pojavlaunch.aerix.bridge.AssetType.MOD; AerixDownloadRequest.open(net.kdt.pojavlaunch.aerix.bridge.AssetType.MOD, onNavigate) }
            NavGroup.SOCIAL -> onNavigate(LauncherSection.MULTIPLAYER)
            NavGroup.HOST -> onNavigate(LauncherSection.HOST)
        }
    }

    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(46.dp)) {
            // Account
            val accShape = RoundedCornerShape(24.dp)
            Row(
                Modifier.align(Alignment.CenterStart).clip(accShape).pressClickable { onNavigate(LauncherSection.ACCOUNTS) }.padding(start = 2.dp, end = 10.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AerixImageWell(image = account?.face, fallback = R.drawable.aerix_head_steve, size = 44.dp, radius = 22.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(account?.username ?: "Add account", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
                    Text(account?.authType?.name?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "No account", color = Color(0xFFC9C9D6), fontSize = 10.sp)
                }
                Spacer(Modifier.width(6.dp))
                Chevron(0, Color.White, 14.dp)
            }
            // Group tabs: light translucent squares, the active one shows a two-line label and an underline
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NavGroup.values().forEach { g ->
                    val on = g == group
                    val sh = RoundedCornerShape(10.dp)
                    Column(
                        Modifier.height(50.dp).clip(sh).background(if (on) Color(0x77FFFFFF) else Color(0x44FFFFFF))
                            .border(BorderStroke(1.dp, Color(0x55FFFFFF)), sh)
                            .pressClickable(role = Role.Tab) { firstOf(g) }.padding(horizontal = if (on) 12.dp else 11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(g.icon), g.label, tint = Color.White, modifier = Modifier.size(24.dp))
                            if (on) Column {
                                Text("BLANC:", color = Color(0xFFE8E8F2), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                Text(g.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black, maxLines = 1)
                            }
                        }
                        if (on) Box(Modifier.padding(top = 3.dp).width(40.dp).height(2.dp).background(Color.White))
                    }
                }
            }
            // Right: logs + settings squares
            Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(R.drawable.aerix_ic_terminal_outlined to LauncherSection.LOGS, R.drawable.aerix_ic_settings_filled to LauncherSection.SETTINGS).forEach { (icon, target) ->
                    val sh = RoundedCornerShape(10.dp)
                    Box(
                        Modifier.size(46.dp).clip(sh).background(Color(0x44FFFFFF)).border(BorderStroke(1.dp, Color(0x55FFFFFF)), sh)
                            .pressClickable(role = Role.Button) { onNavigate(target) },
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(icon), null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        if (subs.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            val pill = RoundedCornerShape(12.dp)
            Row(
                Modifier.clip(pill).background(Color(0x55FFFFFF)).border(BorderStroke(1.dp, Color(0x55FFFFFF)), pill).padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                subs.forEachIndexed { i, sub ->
                    val on = sub.on(section)
                    if (i > 0) Text("|", color = Color(0x88FFFFFF), fontSize = 12.sp)
                    Text(
                        sub.label, color = Color.White, fontSize = 12.sp, fontWeight = if (on) FontWeight.Black else FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(9.dp)).then(if (on) Modifier.background(Color(0x44000000)) else Modifier)
                            .pressClickable(role = Role.Tab) { sub.go(onNavigate) }.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
