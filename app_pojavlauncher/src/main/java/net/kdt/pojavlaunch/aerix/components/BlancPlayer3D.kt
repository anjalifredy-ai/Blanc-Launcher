package net.kdt.pojavlaunch.aerix.components

import android.graphics.Bitmap
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Full 3D player for the wardrobe: drag to turn it in any direction, pinch to zoom, plays emotes.
 * [capeFrames] are cycled (about 8 per second) so animated capes move. [onFailed] is called when the
 * device has no WebGL, so the caller can show a flat picture instead.
 */
@Composable
fun BlancPlayer3D(
    skin: Bitmap?,
    slim: Boolean,
    capeFrames: List<Bitmap>,
    emote: String?,
    modifier: Modifier = Modifier,
    onFailed: () -> Unit = {}
) {
    val context = LocalContext.current
    val player = remember { AerixPlayerSkin(context.applicationContext) }
    var ready by remember { mutableStateOf(false) }
    var painted by remember { mutableStateOf(false) }

    DisposableEffect(player) {
        player.viewerReadyCallback = { ready = true }
        player.viewerErrorCallback = { onFailed() }
        player.skinPaintedCallback = { ok -> if (ok) painted = true else onFailed() }
        onDispose { player.destroy() }
    }

    fun png(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    LaunchedEffect(ready, skin, slim) {
        if (!ready) return@LaunchedEffect
        val bytes = skin?.let { withContext(Dispatchers.Default) { png(it) } }
        player.loadSkinBytes(bytes, if (slim) "slim" else "default")
        player.setInteractionEnabled(true)
        player.setAzimuthAndPitch(24, 8, 60)
        player.evalJs("startEmote('${emote.orEmpty()}')")
    }
    LaunchedEffect(ready, emote) {
        if (ready) player.evalJs("startEmote('${emote.orEmpty()}')")
    }
    LaunchedEffect(ready, capeFrames) {
        if (!ready) return@LaunchedEffect
        if (capeFrames.isEmpty()) { player.loadCapeBytes(null); return@LaunchedEffect }
        var i = 0
        while (true) {
            val f = capeFrames[i % capeFrames.size]
            player.loadCapeBytes(withContext(Dispatchers.Default) { png(f) })
            if (capeFrames.size == 1) break
            i++
            delay(125)
        }
    }

    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize().alpha(if (painted) 1f else 0.01f),
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    val wv = player.loadWebView(ctx) { }
                    // The preview sits next to lists: keep the finger on the player while turning it.
                    wv.setOnTouchListener { v, _ -> v.parent?.requestDisallowInterceptTouchEvent(true); false }
                    addView(wv, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
            }
        )
    }
}
