package net.kdt.pojavlaunch.aerix.ui.screens

import net.kdt.pojavlaunch.aerix.ui.pressClickable
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import net.kdt.pojavlaunch.aerix.bridge.AerixSkinPreset
import net.kdt.pojavlaunch.aerix.bridge.PojavAccountBridge
import java.io.File
import java.io.FileOutputStream

private val tones = longArrayOf(0xFFF5CBA7, 0xFFE8B98C, 0xFFD39B6F, 0xFFB57A52, 0xFF8D5A3B, 0xFF6B4226, 0xFFFFE0C8, 0xFFA8D5A2).map { it.toInt() }
private val hairs = longArrayOf(0xFF1B1B1B, 0xFF4A2F1B, 0xFF8B5A2B, 0xFFE0B44C, 0xFFB5381E, 0xFFEDEDED, 0xFF2E7D32, 0xFF2AA3D6, 0xFFE0559C, 0xFF3DA35D).map { it.toInt() }
private val shirts = longArrayOf(
    0xFF4CAF50, 0xFFE0455C, 0xFF2E86DE, 0xFF27AE60, 0xFFF39C12, 0xFF1F1F2E,
    0xFFECF0F1, 0xFFE056A0, 0xFF16A085, 0xFF7F8C8D, 0xFFD35400, 0xFF34495E
).map { it.toInt() }
private val pants = longArrayOf(0xFF2C3E50, 0xFF1B1B1B, 0xFF4A5A8A, 0xFF6D4C41, 0xFF2E7D32, 0xFF7F8C8D).map { it.toInt() }
private val accents = longArrayOf(0xFFFFFFFF, 0xFF111111, 0xFFFFD54F, 0xFF80DEEA).map { it.toInt() }

/** Skin number [n] of the built-in library: tones x hair x shirt x pants x accent = 23,040 looks. */
private fun skinFor(n: Int): Bitmap {
    var k = n
    val tone = tones[k % tones.size]; k /= tones.size
    val hair = hairs[k % hairs.size]; k /= hairs.size
    val shirt = shirts[k % shirts.size]; k /= shirts.size
    val pant = pants[k % pants.size]; k /= pants.size
    val accent = accents[k % accents.size]
    return PojavAccountBridge.generateSkinBitmap(tone, hair, 0xFF1B2A41.toInt(), shirt, accent, shirt, pant, 0xFF222222.toInt())
}

private const val LIBRARY_SIZE = 23040

// Richer palettes for the Customize tab
private fun pal(vararg v: Long) = v.map { it.toInt() }
private val xTones = pal(0xFFFFE0C8, 0xFFF5CBA7, 0xFFE8B98C, 0xFFD39B6F, 0xFFC68642, 0xFFB57A52, 0xFF8D5A3B, 0xFF6B4226, 0xFF4A2C17, 0xFFA8D5A2, 0xFFB0C4DE, 0xFFD8B4F8)
private val xHairs = pal(0xFF0B0B0B, 0xFF1B1B1B, 0xFF3B2414, 0xFF4A2F1B, 0xFF6B4423, 0xFF8B5A2B, 0xFFC9A66B, 0xFFE0B44C, 0xFFF5E6A8, 0xFFB5381E, 0xFFD2691E, 0xFFEDEDED, 0xFF9E9E9E, 0xFF2E7D32, 0xFF2AA3D6, 0xFF3F51B5, 0xFF7E57C2, 0xFFE0559C, 0xFFFF4081, 0xFF00E5FF)
private val xEyes = pal(0xFF1B2A41, 0xFF3E2723, 0xFF1B5E20, 0xFF0D47A1, 0xFF4FC3F7, 0xFF8E24AA, 0xFFE53935, 0xFFFFC107, 0xFF111111, 0xFFECEFF1)
private val xShirts = pal(
    0xFF4CAF50, 0xFFE0455C, 0xFF2E86DE, 0xFF27AE60, 0xFFF39C12, 0xFF1F1F2E, 0xFFECF0F1, 0xFFE056A0, 0xFF16A085, 0xFF7F8C8D, 0xFFD35400, 0xFF34495E,
    0xFF6A1B9A, 0xFF00BCD4, 0xFFFFD54F, 0xFFB71C1C, 0xFF1A237E, 0xFF004D40, 0xFF3E2723, 0xFFFF7043, 0xFF9C27B0, 0xFF607D8B, 0xFF000000, 0xFFFFFFFF
)
private val xPants = pal(0xFF2C3E50, 0xFF1B1B1B, 0xFF4A5A8A, 0xFF6D4C41, 0xFF2E7D32, 0xFF7F8C8D, 0xFF000000, 0xFF37474F, 0xFF1A237E, 0xFFB71C1C, 0xFFF5F5F5, 0xFF5D4037)
private val xShoes = pal(0xFF222222, 0xFF000000, 0xFFFFFFFF, 0xFF5D4037, 0xFFB71C1C, 0xFF1565C0, 0xFFFFD54F, 0xFF2E7D32)
private val xAccents = pal(0xFFFFFFFF, 0xFF111111, 0xFFFFD54F, 0xFF80DEEA, 0xFFFF4081, 0xFF69F0AE, 0xFFFF6D00, 0xFF7C4DFF)

/** Real, hand-made skins: popular creators' skins, loaded live from public skin servers. */
private val featuredNames = listOf(
    "Technoblade",
    "Dream",
    "GeorgeNotFound",
    "Sapnap",
    "TommyInnit",
    "Tubbo_",
    "Ph1LzA",
    "WilburSoot",
    "Skeppy",
    "BadBoyHalo",
    "Grian",
    "MumboJumbo",
    "Etho",
    "xisumavoid",
    "CaptainSparklez",
    "DanTDM",
    "Dinnerbone",
    "jeb_",
    "Notch",
    "Herobrine",
    "Fruitberries",
    "Illumina",
    "Fundy",
    "Quackity",
    "Punz",
    "Karl_Jacobs",
    "Nihachu",
    "Eret",
    "Ranboo",
    "Callahan",
    "Antfrost",
    "Sneegsnag",
    "iJevin",
    "Aphmau",
    "Stampylonghead",
    "LDShadowLady",
    "Smajor1995",
    "Pearlescent_Moon",
    "Vikkstar123",
    "Wisp",
    "Philza",
    "Jschlatt",
    "Hbomb94",
    "Cubfan135",
    "Preston",
    "PopularMMOs",
    "iballisticsquid",
    "iskall85",
    "Docm77",
    "Zedaph",
    "BdoubleO100",
    "Keralis",
    "Rendog",
    "GenerikB",
    "TangoTek",
    "Impulse_SV",
    "ZombieCleo",
    "Hypno",
    "GoodTimesWithScar",
    "Jevin",
    "Mythical",
    "TheDiamondMinecart",
    "Sssniperwolf",
    "EthosLab",
    "Wolfeei",
    "Dantdm",
    "Ssundee",
    "Lachlan",
    "Bajan_Canadian",
    "SB737",
    "PrestonPlayz",
    "UnspeakableGaming",
    "Crainer",
    "Aaronthegreat",
    "Fwhip",
    "ItsFunneh",
    "KreekCraft",
    "Dolphin",
    "Mizuki",
    "Ludwig",
    "Sylvee",
    "Foolish_Gamers",
    "Slimecicle",
    "Michaelmcchill",
    "Sneakymouse",
    "Tapl",
    "Shubble",
    "Smallishbeans",
    "Fit",
    "Ironmouse",
    "Mrbeast6000",
    "Gamerboy80",
    "Seapeekay",
    "Skizzleman",
    "Vegetta777",
    "Willyrex",
    "Auronplay",
    "Alexby11",
    "Rubius",
    "Mangel",
    "Luzu",
    "Wismichu",
    "Timba",
    "Goldenglue",
    "Doni",
    "Sk4pe",
    "Ranbooalts",
    "Cellbit",
    "Fresh",
    "Nubbi",
    "Mr_Steve",
    "Alex_",
    "Steve_",
    "Enderman",
    "Creeper_",
    "Skeleton_",
    "Zombie_",
    "Pigman_",
    "Villager_",
    "Wither_",
    "Piglin_",
    "Axolotl_",
    "Warden_"
)

private fun bodyUrl(name: String) = "https://mc-heads.net/body/$name/right"
private fun skinUrls(name: String) = listOf("https://minotar.net/skin/$name.png", "https://mc-heads.net/skin/$name", "https://crafatar.com/skins/$name")

/** Downloads a player's skin texture from a public skin server (blocking, call off the main thread). */
private fun downloadSkin(name: String): android.graphics.Bitmap? {
    for (u in skinUrls(name)) {
        try {
            val c = java.net.URL(u).openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 8000; c.setRequestProperty("User-Agent", "BlancLauncher")
            c.inputStream.use { return android.graphics.BitmapFactory.decodeStream(it) ?: continue }
        } catch (_: Throwable) { }
    }
    return null
}

/** Back face of the 64x32 cape sheet, enlarged so it reads as a cape preview. */
private fun capePreview(spec: net.kdt.pojavlaunch.aerix.client.ClientCapeSpec): androidx.compose.ui.graphics.ImageBitmap {
    val sheet = net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.buildCapeAndElytraBitmap(spec)
    val face = Bitmap.createBitmap(sheet, 1, 1, 10, 16)
    return Bitmap.createScaledBitmap(face, 10 * 12, 16 * 12, false).asImageBitmap()
}

/** Wardrobe: browse a huge built-in skin library, look up any player's skin by name, equip with one tap. */
@Composable
fun BlancWardrobe(activity: FragmentActivity) {
    val context = LocalContext.current
    val account = PojavAccountBridge.current
    var tab by remember { mutableIntStateOf(0) }
    var selected by remember { mutableIntStateOf(0) }
    var slim by remember { mutableStateOf(false) }
    var lookup by remember { mutableStateOf("") }
    var offset by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val saved = remember { PojavAccountBridge.loadSavedSkinPresets(context) }
    val tabs = listOf("Featured", "Capes", "Emotes", "Colors", "Customize", "Saved", "Find player")
    var featured by remember { mutableStateOf(featuredNames.first()) }
    var emoteSel by remember { mutableStateOf(net.kdt.pojavlaunch.aerix.client.BlancEmotes.all.first().id) }
    var wheel by remember { mutableStateOf(net.kdt.pojavlaunch.aerix.client.BlancStore.wheel()) }
    var buy by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var capeSel by remember { mutableStateOf(net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.effectiveCapeSpec().id) }
    var cTone by remember { mutableIntStateOf(0) }
    var cHair by remember { mutableIntStateOf(1) }
    var cShirt by remember { mutableIntStateOf(0) }
    var cPants by remember { mutableIntStateOf(0) }
    var cAccent by remember { mutableIntStateOf(0) }
    var cEyes by remember { mutableIntStateOf(0) }
    var cShoes by remember { mutableIntStateOf(0) }

    fun toast(t: String) = Toast.makeText(context, t, Toast.LENGTH_SHORT).show()
    fun equipBitmap(id: String, label: String, make: () -> Bitmap) {
        val acc = account ?: run { toast("Add an account first"); return }
        busy = true
        Thread {
            val file = File(PojavAccountBridge.skinsDirectory(), "$id.png")
            val bmp = make()
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val preview = PojavAccountBridge.renderSkinBodyPreview(bmp).asImageBitmap()
            activity.runOnUiThread {
                PojavAccountBridge.equipSkinPreset(context, acc, AerixSkinPreset(id, label, file, preview)) { ok ->
                    busy = false; toast(if (ok) "Skin equipped" else "Could not equip skin")
                }
            }
        }.start()
    }

    fun equipGenerated(n: Int) = equipBitmap("blanc-$n", "Blanc #$n") { skinFor(n) }
    fun equipFeatured(name: String) {
        val acc = account ?: run { toast("Add an account first"); return }
        busy = true
        PojavAccountBridge.equipOnlineSkin(context, acc, name, skinUrls(name), slim) { ok ->
            busy = false; toast(if (ok) "$name skin equipped" else "Could not load that skin (check internet)")
        }
    }
    fun equipEmote(id: String) {
        val e = net.kdt.pojavlaunch.aerix.client.BlancEmotes.all.firstOrNull { it.id == id } ?: return
        if (!net.kdt.pojavlaunch.aerix.client.BlancStore.owns(id)) { buy = e.title to e.priceInr; return }
        wheel = if (id in wheel) wheel - id else (wheel + id).takeLast(8)
        net.kdt.pojavlaunch.aerix.client.BlancStore.setWheel(wheel)
        toast(if (id in wheel) "${e.title} added to your emote wheel" else "${e.title} removed from wheel")
    }
    fun equipCape(id: String) {
        val spec = net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.capes.firstOrNull { it.id == id } ?: return
        if (!net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.canEquipCape(spec)) {
            if (spec.priceInr > 0) buy = spec.title to spec.priceInr else toast("This cape is locked")
            return
        }
        net.kdt.pojavlaunch.aerix.client.AerixClientStore.equippedCapeId = id
        net.kdt.pojavlaunch.aerix.client.AerixClientStore.persist()
        val app = context.applicationContext
        net.kdt.pojavlaunch.PojavApplication.sExecutorService.execute {
            synchronized(net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics) {
                net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.syncCapeAssetsToAllClientInstances(app)
            }
        }
        toast("${spec.title} cape equipped")
    }

    buy?.let { (title, price) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { buy = null },
            title = { Text("$title  \u20B9$price") },
            text = { Text(if (net.kdt.pojavlaunch.aerix.client.BlancStore.PAYMENTS_READY) "Confirm to buy." else "This is a premium item. Payments are not live yet - it unlocks the moment the store opens. Nothing is charged now.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { buy = null }) { Text("OK") } }
        )
    }

    Box(Modifier.fillMaxSize().background(Blanc.ink).background(Brush.radialGradient(listOf(Color(0x444CAF50), Color.Transparent), radius = 900f))) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 640.dp
            Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        Text("WARDROBE", color = Blanc.dim, fontSize = 10.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                        Text("Skins", color = Blanc.ivory, fontSize = 22.sp, fontWeight = FontWeight.Black)
                        Text("Real skins and animated capes. Tap one, then Equip.", color = Blanc.dim, fontSize = 11.sp)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tabs.forEachIndexed { i, label ->
                            val on = i == tab
                            Text(
                                label, color = if (on) Color.White else Blanc.dim, fontSize = 12.sp, fontWeight = if (on) FontWeight.Black else FontWeight.Medium,
                                modifier = Modifier.clip(CircleShape)
                                    .then(if (on) Modifier.background(Blanc.hero) else Modifier.background(Blanc.card).border(BorderStroke(1.dp, Blanc.line), CircleShape))
                                    .pressClickable { tab = i }.padding(horizontal = 18.dp, vertical = 9.dp)
                            )
                        }
                    }
                    when (tab) {
                        0 -> LazyVerticalGrid(
                            columns = GridCells.Adaptive(104.dp), modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 72.dp)
                        ) {
                            items(featuredNames, key = { it }) { name ->
                                val img = rememberRemoteBitmap(bodyUrl(name), targetMinEdgePx = 256)
                                val on = featured == name
                                val shape = RoundedCornerShape(16.dp)
                                Column(
                                    Modifier.height(168.dp).clip(shape).background(if (on) Blanc.cardHi else Blanc.card)
                                        .border(BorderStroke(if (on) 1.5.dp else 1.dp, if (on) Blanc.violet else Blanc.line), shape)
                                        .pressClickable { featured = name }.padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                        else Text("...", color = Blanc.dim)
                                    }
                                    Text(name, color = Blanc.ivory, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        1 -> LazyVerticalGrid(
                            columns = GridCells.Adaptive(104.dp), modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 72.dp)
                        ) {
                            items(net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.capes, key = { it.id }) { spec ->
                                val img = remember(spec.id) { capePreview(spec) }
                                val locked = !net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.canEquipCape(spec)
                                val on = capeSel == spec.id
                                val shape = RoundedCornerShape(16.dp)
                                Column(
                                    Modifier.height(190.dp).clip(shape).background(if (on) Blanc.cardHi else Blanc.card)
                                        .border(BorderStroke(if (on) 1.5.dp else 1.dp, if (on) Blanc.violet else Blanc.line), shape)
                                        .pressClickable { capeSel = spec.id }.padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Image(img, null, Modifier.weight(1f).fillMaxWidth(), contentScale = ContentScale.Fit,
                                        filterQuality = androidx.compose.ui.graphics.FilterQuality.None, alpha = if (locked) 0.4f else 1f)
                                    Text(spec.title, color = Blanc.ivory, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (spec.priceInr > 0 && locked) Text("FREE", color = Color(0xFF4CAF50), fontSize = 12.sp, fontWeight = FontWeight.Black)
                                    else Text(spec.subtitle, color = Blanc.dim, fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        2 -> LazyVerticalGrid(
                            columns = GridCells.Adaptive(104.dp), modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 72.dp)
                        ) {
                            items(net.kdt.pojavlaunch.aerix.client.BlancEmotes.all, key = { it.id }) { e ->
                                val owned = net.kdt.pojavlaunch.aerix.client.BlancStore.owns(e.id)
                                val on = emoteSel == e.id
                                val shape = RoundedCornerShape(16.dp)
                                Column(
                                    Modifier.height(120.dp).clip(shape).background(if (on) Blanc.cardHi else Blanc.card)
                                        .border(BorderStroke(if (on) 1.5.dp else 1.dp, if (on) Blanc.violet else Blanc.line), shape)
                                        .pressClickable { emoteSel = e.id }.padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(if (e.premium) "ANIMATED" else "BASIC", color = if (e.premium) Color(0xFFF2C14E) else Blanc.dim, fontSize = 9.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Black)
                                    Text(e.title, color = Blanc.ivory, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(if (owned) (if (e.id in wheel) "On wheel" else "Owned") else "\u20B9${e.priceInr}", color = if (owned) Color(0xFF4CAF50) else Color(0xFFF2C14E),
                                        fontSize = 11.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                        3 -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("More skins", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(CircleShape).background(Blanc.cardHi).pressClickable { offset = (offset + 48) % LIBRARY_SIZE }.padding(horizontal = 14.dp, vertical = 7.dp))
                                Text("Random", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(CircleShape).background(Blanc.cardHi).pressClickable { offset = (0 until LIBRARY_SIZE).random() }.padding(horizontal = 14.dp, vertical = 7.dp))
                            }
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(92.dp), modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 12.dp)
                            ) {
                                items((0 until 96).map { (offset + it * 211) % LIBRARY_SIZE }, key = { it }) { n ->
                                    val preview = remember(n) { PojavAccountBridge.renderSkinBodyPreview(skinFor(n)).asImageBitmap() }
                                    val on = selected == n
                                    val shape = RoundedCornerShape(16.dp)
                                    Box(
                                        Modifier.height(128.dp).clip(shape).background(if (on) Blanc.cardHi else Blanc.card)
                                            .border(BorderStroke(if (on) 1.5.dp else 1.dp, if (on) Blanc.violet else Blanc.line), shape)
                                            .pressClickable { selected = n }.padding(8.dp),
                                        contentAlignment = Alignment.Center
                                    ) { Image(preview, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                                }
                            }
                        }
                        4 -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Build your own look. Pick every part, then Equip.", color = Blanc.dim, fontSize = 12.sp)
                            val rows = listOf(
                                Triple("Skin tone", xTones, cTone), Triple("Hair", xHairs, cHair), Triple("Eyes", xEyes, cEyes), Triple("Shirt", xShirts, cShirt),
                                Triple("Pants", xPants, cPants), Triple("Shoes", xShoes, cShoes), Triple("Accent / trim", xAccents, cAccent)
                            )
                            rows.forEachIndexed { r, (label, list, cur) ->
                                Text(label, color = Blanc.ivory, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    list.forEachIndexed { i, c ->
                                        Box(
                                            Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                                                .border(BorderStroke(if (i == cur) 2.5.dp else 1.dp, if (i == cur) Blanc.violet else Blanc.line), CircleShape)
                                                .pressClickable { when (r) { 0 -> cTone = i; 1 -> cHair = i; 2 -> cEyes = i; 3 -> cShirt = i; 4 -> cPants = i; 5 -> cShoes = i; else -> cAccent = i } }
                                        )
                                    }
                                }
                            }
                            val custom = { PojavAccountBridge.generateSkinBitmap(xTones[cTone], xHairs[cHair], xEyes[cEyes], xShirts[cShirt], xAccents[cAccent], xShirts[cShirt], xPants[cPants], xShoes[cShoes]) }
                            val prev = remember(cTone, cHair, cEyes, cShirt, cPants, cShoes, cAccent) { PojavAccountBridge.renderSkinBodyPreview(custom()).asImageBitmap() }
                            Image(prev, null, Modifier.height(170.dp).fillMaxWidth(), contentScale = ContentScale.Fit)
                            Text(
                                if (busy) "..." else "EQUIP THIS LOOK", color = Color.White, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Black,
                                modifier = Modifier.clip(CircleShape).background(Blanc.hero).pressClickable(enabled = !busy) {
                                    equipBitmap("blanc-custom-$cTone-$cHair-$cEyes-$cShirt-$cPants-$cShoes-$cAccent", "My look", custom)
                                }.padding(horizontal = 28.dp, vertical = 12.dp)
                            )
                            Spacer(Modifier.height(60.dp))
                        }
                        5 -> LazyVerticalGrid(
                            columns = GridCells.Adaptive(92.dp), modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(saved, key = { it.id }) { preset ->
                                val shape = RoundedCornerShape(16.dp)
                                Column(
                                    Modifier.height(140.dp).clip(shape).background(Blanc.card).border(BorderStroke(1.dp, Blanc.line), shape)
                                        .pressClickable {
                                            val acc = account
                                            if (acc == null) toast("Add an account first")
                                            else PojavAccountBridge.equipSkinPreset(context, acc, preset) { ok -> toast(if (ok) "Skin equipped" else "Could not equip skin") }
                                        }.padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    preset.preview?.let { Image(it, null, Modifier.weight(1f).fillMaxWidth(), contentScale = ContentScale.Fit) }
                                    Text(preset.name, color = Blanc.ivory, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Type any Minecraft player's name to copy their skin.", color = Blanc.dim, fontSize = 12.sp)
                            OutlinedTextField(lookup, { lookup = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Player name") })
                            Text(
                                if (busy) "Working..." else "GET SKIN", color = Color.White, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Black,
                                modifier = Modifier.clip(CircleShape).background(Blanc.hero).pressClickable(enabled = !busy && lookup.isNotBlank()) {
                                    val acc = account
                                    if (acc == null) { toast("Add an account first"); return@pressClickable }
                                    val name = lookup.trim()
                                    busy = true
                                    PojavAccountBridge.equipOnlineSkin(
                                        context, acc, name,
                                        listOf("https://minotar.net/skin/$name.png", "https://crafatar.com/skins/$name"), slim
                                    ) { ok -> busy = false; toast(if (ok) "Skin of $name equipped" else "Could not find that player") }
                                }.padding(horizontal = 26.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
                if (wide) {
                    val shape = RoundedCornerShape(24.dp)
                    Column(
                        Modifier.width(340.dp).fillMaxHeight().clip(shape).background(Blanc.card).border(BorderStroke(1.dp, Blanc.line), shape).padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val preview = remember(selected) { PojavAccountBridge.renderSkinBodyPreview(skinFor(selected)).asImageBitmap() }
                        val sideImg = when (tab) {
                            0 -> rememberRemoteBitmap(bodyUrl(featured), targetMinEdgePx = 384)
                            1 -> remember(capeSel) { net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.capes.firstOrNull { it.id == capeSel }?.let { capePreview(it) } }
                            2 -> null
                            else -> preview
                        }
                        Text(when (tab) { 0 -> featured; 1 -> net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.capes.firstOrNull { it.id == capeSel }?.title ?: "Cape"; 2 -> net.kdt.pojavlaunch.aerix.client.BlancEmotes.all.firstOrNull { it.id == emoteSel }?.title ?: "Emote"; else -> "Blanc #$selected" },
                            color = Blanc.ivory, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        var playerFailed by remember { mutableStateOf(false) }
                        val plain = remember(selected) { skinFor(selected) }
                        val fetched by produceState<android.graphics.Bitmap?>(null, featured, tab) {
                            value = if (tab <= 2) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { downloadSkin(featured) } else null
                        }
                        val frames = remember(capeSel, tab) {
                            val spec = net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.capes.firstOrNull { it.id == capeSel }
                            if (tab != 1 || spec == null) emptyList()
                            else if (spec.animated) (0 until 12).map { net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.buildAnimatedCapeFrameBitmap(spec, it, 12) }
                            else listOf(net.kdt.pojavlaunch.aerix.client.AerixClientCosmetics.buildCapeAndElytraBitmap(spec))
                        }
                        if (!playerFailed) {
                            net.kdt.pojavlaunch.aerix.components.BlancPlayer3D(
                                skin = fetched ?: plain, slim = slim, capeFrames = frames,
                                emote = if (tab == 2) emoteSel else null,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                onFailed = { playerFailed = true }
                            )
                        } else if (sideImg != null) Image(sideImg, null, Modifier.weight(1f).fillMaxWidth(), contentScale = ContentScale.Fit,
                            filterQuality = if (tab == 1) androidx.compose.ui.graphics.FilterQuality.None else androidx.compose.ui.graphics.FilterQuality.Low)
                        else Spacer(Modifier.weight(1f))
                        Text("Drag to turn the player", color = Blanc.dim, fontSize = 9.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Wide" to false, "Slim" to true).forEach { (label, value) ->
                                Text(
                                    label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(CircleShape).background(if (slim == value) Blanc.violet else Blanc.cardHi).pressClickable {
                                        slim = value
                                        account?.let { PojavAccountBridge.setSlimModel(context, it, value) }
                                    }.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Text(
                            if (busy) "..." else "EQUIP", color = Color.White, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Black,
                            modifier = Modifier.fillMaxWidth().clip(CircleShape).background(Blanc.hero).pressClickable(enabled = !busy) { when (tab) { 0 -> equipFeatured(featured); 1 -> equipCape(capeSel); 2 -> equipEmote(emoteSel); else -> equipGenerated(selected) } }
                                .padding(vertical = 12.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
            if (!wide && tab <= 3) {
                Text(
                    if (busy) "..." else when (tab) { 0 -> "EQUIP $featured"; 1 -> "EQUIP CAPE"; 2 -> "ADD TO WHEEL"; else -> "EQUIP #$selected" }, color = Color.White, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).clip(CircleShape).background(Blanc.hero)
                        .pressClickable(enabled = !busy) { when (tab) { 0 -> equipFeatured(featured); 1 -> equipCape(capeSel); 2 -> equipEmote(emoteSel); else -> equipGenerated(selected) } }.padding(horizontal = 28.dp, vertical = 12.dp)
                )
            }
        }
    }
}
