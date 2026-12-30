package net.kdt.pojavlaunch.aerix.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import net.kdt.pojavlaunch.R

/** Keeps music playing while Minecraft is open. Controlled by notification buttons and the in-game menu. */
class MusicService : Service() {
    companion object {
        const val ACTION_TOGGLE = "net.kdt.pojavlaunch.music.TOGGLE"
        const val ACTION_NEXT = "net.kdt.pojavlaunch.music.NEXT"
        const val ACTION_PREV = "net.kdt.pojavlaunch.music.PREV"
        const val ACTION_STOP = "net.kdt.pojavlaunch.music.STOP"
        private const val CHANNEL = "blanc_music"
        private const val ID = 4412
        private var instance: MusicService? = null
        fun refresh() { instance?.update() }

        /** Used from the game process (menu): sends a control action to the launcher-process player. */
        @JvmStatic fun send(context: Context, action: String) {
            val i = Intent(context, MusicService::class.java).setAction(action)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        MusicPlayer.init(this)
        if (Build.VERSION.SDK_INT >= 26) {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Music", NotificationManager.IMPORTANCE_LOW))
        }
        goForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        when (intent?.action) {
            ACTION_TOGGLE -> MusicPlayer.toggle()
            ACTION_NEXT -> MusicPlayer.next()
            ACTION_PREV -> MusicPlayer.prev()
            ACTION_STOP -> { MusicPlayer.stop(); stopSelf() }
        }
        if (MusicPlayer.queue.isEmpty()) { stopSelf(); return START_NOT_STICKY }
        update()
        return START_NOT_STICKY
    }

    private fun pi(action: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, MusicService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun build(): Notification {
        val t = MusicPlayer.current
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.aerix_ic_play_arrow_filled)
            .setContentTitle(t?.title ?: "Blanc Music")
            .setContentText(t?.artist ?: "")
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .addAction(android.R.drawable.ic_media_previous, "Previous", pi(ACTION_PREV, 1))
            .addAction(if (MusicPlayer.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (MusicPlayer.playing) "Pause" else "Play", pi(ACTION_TOGGLE, 2))
            .addAction(android.R.drawable.ic_media_next, "Next", pi(ACTION_NEXT, 3))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", pi(ACTION_STOP, 4))
            .build()
    }

    private fun goForeground() {
        val n = build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(ID, n)
    }

    private fun update() {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, build())
    }

    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
}
