package net.kdt.pojavlaunch.aerix.vc

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import net.kdt.pojavlaunch.R

/** Foreground service that keeps the mic / screen share alive while the game is on screen. */
class VcService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "LEAVE") { VcSession.leave(this); stopSelf(); return START_NOT_STICKY }
        val mic = intent?.getBooleanExtra("mic", false) ?: false
        val projection = intent?.getBooleanExtra("projection", false) ?: false
        val title = intent?.getStringExtra("title") ?: "Voice"
        if (Build.VERSION.SDK_INT >= 26) {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(NotificationChannel("blanc_vc", "Voice chat", NotificationManager.IMPORTANCE_LOW))
        }
        val leave = PendingIntent.getService(this, 7, Intent(this, VcService::class.java).setAction("LEAVE"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, "blanc_vc").setSmallIcon(R.drawable.aerix_ic_play_arrow_filled)
            .setContentTitle("In voice: $title").setContentText("Blanc VC is connected").setOngoing(true).setSilent(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Leave", leave).build()
        if (Build.VERSION.SDK_INT >= 29) {
            var type = if (mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            if (projection) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            startForeground(4413, n, type)
        } else startForeground(4413, n)
        return START_NOT_STICKY
    }
}
