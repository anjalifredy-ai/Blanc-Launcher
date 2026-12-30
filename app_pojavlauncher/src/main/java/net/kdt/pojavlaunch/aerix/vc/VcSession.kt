package net.kdt.pojavlaunch.aerix.vc

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.livekit.android.LiveKit
import io.livekit.android.room.Room
import io.livekit.android.room.track.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The one active voice/live room. Lives in the launcher process so a call keeps going while Minecraft runs. */
object VcSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var room: Room? = null; private set
    var info by mutableStateOf<VcRoom?>(null); private set
    var connected by mutableStateOf(false); private set
    var status by mutableStateOf(""); private set
    var isOwner by mutableStateOf(false); private set
    var canPublish by mutableStateOf(true); private set
    /** Bumped on every room event so Compose re-reads participants and track state. */
    var tick by mutableIntStateOf(0); private set
    private var eventsJob: Job? = null
    private var touchJob: Job? = null

    fun bump() { tick++ }

    suspend fun join(ctx: Context, target: VcRoom, name: String, micGranted: Boolean) {
        if (info?.id == target.id && connected) return
        leave(ctx)
        info = target; status = "Connecting…"
        try {
            val t = VcApi.token(ctx, target, name)
            isOwner = t.owner; canPublish = t.canPublish
            val r = LiveKit.create(ctx.applicationContext)
            room = r
            eventsJob = scope.launch { r.events.events.collect { tick++ } }
            r.connect(t.url, t.token)
            connected = true; status = ""
            startService(ctx, micGranted && t.canPublish)
            if (t.canPublish && micGranted && target.kind == "vc") r.localParticipant.setMicrophoneEnabled(true)
            if (target.kind == "live" && t.owner) touchJob = scope.launch { while (true) { VcApi.touch(ctx, target.id); delay(30_000) } }
            tick++
        } catch (e: Exception) {
            status = e.message ?: "Could not connect"
            runCatching { room?.release() }; room = null; connected = false
            stopService(ctx)
        }
    }

    fun leave(ctx: Context) {
        touchJob?.cancel(); eventsJob?.cancel()
        runCatching { room?.disconnect(); room?.release() }
        room = null; connected = false; info = null; status = ""; isOwner = false
        stopService(ctx)
    }

    fun micOn(): Boolean { val p = room?.localParticipant?.getTrackPublication(Track.Source.MICROPHONE); return p != null && !p.muted }
    fun camOn(): Boolean = room?.localParticipant?.getTrackPublication(Track.Source.CAMERA) != null
    fun screenOn(): Boolean = room?.localParticipant?.getTrackPublication(Track.Source.SCREEN_SHARE) != null

    fun setMic(on: Boolean) { scope.launch { runCatching { room?.localParticipant?.setMicrophoneEnabled(on) }; tick++ } }
    fun setCam(on: Boolean) { scope.launch { runCatching { room?.localParticipant?.setCameraEnabled(on) }; tick++ } }
    fun setScreen(ctx: Context, on: Boolean, permissionData: Intent?) {
        scope.launch {
            if (on && permissionData != null) { startService(ctx, canPublish, projection = true); delay(300) }
            runCatching {
                if (on) room?.localParticipant?.setScreenShareEnabled(true, io.livekit.android.room.track.screencapture.ScreenCaptureParams(permissionData!!))
                else room?.localParticipant?.setScreenShareEnabled(false)
            }
            if (!on) startService(ctx, canPublish)
            tick++
        }
    }

    private fun startService(ctx: Context, mic: Boolean, projection: Boolean = false) {
        val i = Intent(ctx, VcService::class.java).putExtra("mic", mic).putExtra("projection", projection).putExtra("title", info?.title ?: "Voice")
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
    }
    private fun stopService(ctx: Context) { ctx.stopService(Intent(ctx, VcService::class.java)) }
}
