package com.xly.u_8th.download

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
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.xly.u_8th.MainActivity
import com.xly.u_8th.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

/**
 * Mantiene la app en primer plano (con notificación de progreso) mientras
 * [Downloads] tiene trabajo; el trabajo en sí lo hace [Downloads].
 */
class DownloadService : Service() {

    private var scope: CoroutineScope? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        when (intent?.action) {
            ACTION_CANCEL -> Downloads.cancelAll()
            else -> intent?.getStringExtra(EXTRA_URL)?.let { Downloads.enqueue(this, it) }
        }
        if (scope == null) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { s ->
                s.launch {
                    DownloadBus.status.sample(500).collect { status ->
                        if (!status.running) stop() else notifyProgress(status)
                    }
                }
            }
        }
        if (!DownloadBus.status.value.running) stop()
        return START_NOT_STICKY
    }

    private fun stop() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Descargas", NotificationManager.IMPORTANCE_LOW))
        }
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(DownloadBus.status.value),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
    }

    private fun notifyProgress(status: DownloadStatus) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(status))
    }

    private fun buildNotification(s: DownloadStatus): android.app.Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val items = s.jobs.flatMap { it.items }
        val left = items.count { it.state.active }
        val now = items.filter { it.state == ItemState.DOWNLOADING || it.state == ItemState.CONVERTING }
        val title = when {
            left == 0 -> "Preparando descarga…"
            left == 1 -> "Descargando 1 canción"
            else -> "Descargando · quedan $left"
        }
        val p = s.progress
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_auto_notif)
            .setContentTitle(title)
            .setContentText(now.joinToString(" · ") { it.title }.ifEmpty { s.jobs.lastOrNull { it.active }?.title ?: "" })
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(open)
            .setProgress(100, ((p ?: 0f) * 100).toInt(), p == null)
            .addAction(0, "Cancelar todo", cancel)
            .build()
    }

    override fun onDestroy() {
        scope?.cancel()
        scope = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_URL = "url"
        private const val ACTION_CANCEL = "com.xly.u_8th.download.CANCEL"
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 2001

        /** Encola [url] (compatibilidad con las llamadas de la UI). */
        fun start(context: Context, url: String) {
            Downloads.enqueue(context, url)
        }

        fun cancel(context: Context) = Downloads.cancelAll()

        /** Pone el servicio en primer plano si aún no lo está. */
        internal fun ensureRunning(context: Context) {
            // Desde la web con la app en segundo plano Android puede negarlo;
            // la cola sigue igual (el servidor ya mantiene vivo el proceso).
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
        }
    }
}
