package com.pankqx.tonefer.nearby

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.pankqx.tonefer.R
import com.pankqx.tonefer.ToneferApp
import com.pankqx.tonefer.service.Notifications
import com.pankqx.tonefer.ui.MainActivity
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps a transfer going while the screen is off or another app is open. Runs only during transfers. */
class NearbyService : LifecycleService() {
    private var collecting = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val app = application as ToneferApp
        try {
            ServiceCompat.startForeground(this, ID, build(app.nearby.moves.value.firstOrNull()), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (_: Exception) { stopSelf(); return START_NOT_STICKY }
        if (!collecting) {
            collecting = true
            lifecycleScope.launch {
                val nm = getSystemService(NotificationManager::class.java)
                app.nearby.moves.map { it.firstOrNull() }.distinctUntilChanged { a, b -> a?.id == b?.id && a?.percent == b?.percent }.collect { m ->
                    if (m == null) { stopSelf() } else nm.notify(ID, build(m))
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun build(m: Move?): android.app.Notification = NotificationCompat.Builder(this, Notifications.CH_CONNECTION)
        .setSmallIcon(R.drawable.ic_stat_tonefer)
        .setContentIntent(open(this, m?.person))
        .setOngoing(true).setSilent(true).setOnlyAlertOnce(true).setShowWhen(false).setLocalOnly(true)
        .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        .setContentTitle(m?.let { if (it.sending) "Sending ${it.label} to ${it.name}" else "Receiving ${it.label} from ${it.name}" } ?: "Tonefer")
        .setContentText("Stay close and keep the Wi‑Fi or hotspot on. You can lock the phone.")
        .setProgress(100, m?.percent ?: 0, m == null || m.total <= 0)
        .build()

    companion object {
        private const val ID = 4
        private var next = 5000

        private fun open(context: Context, person: String?) = PendingIntent.getActivity(context, 21,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_SCREEN, "chat:${person.orEmpty()}"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        fun start(context: Context) {
            try { ContextCompat.startForegroundService(context, Intent(context, NearbyService::class.java)) } catch (_: Exception) { }
        }

        /** Something arrived while Tonefer wasn't on screen. */
        fun arrived(context: Context, person: String, name: String, text: String) {
            val nm = NotificationManagerCompat.from(context)
            if (!nm.areNotificationsEnabled()) return
            val n = NotificationCompat.Builder(context, Notifications.CH_TRANSFERS)
                .setSmallIcon(R.drawable.ic_stat_tonefer).setContentTitle(name).setContentText(text)
                .setContentIntent(open(context, person)).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_MESSAGE).build()
            try { nm.notify(next++, n) } catch (_: SecurityException) { }
        }
    }
}
