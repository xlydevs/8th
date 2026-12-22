package com.xly.u_8th.data.backup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.xly.u_8th.EighthApplication
import com.xly.u_8th.MainActivity
import com.xly.u_8th.R
import java.util.zip.ZipException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Importa o exporta en primer plano: copiar la música puede tardar minutos. */
class BackupService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var work: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            val running = work
            if (running == null) stopSelf() else running.cancel()
            return START_NOT_STICKY
        }
        val job = Backup.job
        Backup.job = null
        ensureChannel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        val started = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type) }
        if (work != null) return START_NOT_STICKY
        if (job == null || started.isFailure) {
            if (job != null) Backup.finish(job is BackupJob.Import, false, "No se pudo empezar")
            stopSelf()
            return START_NOT_STICKY
        }
        wakeLock = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "8th:backup")
            ?.apply { acquire(MAX_WAKE_MS) }
        work = scope.launch { run(job) }
        return START_NOT_STICKY
    }

    private suspend fun run(job: BackupJob) {
        val app = EighthApplication.get(this)
        val importing = job is BackupJob.Import
        // El permiso sobre el archivo se va con la pantalla: se guarda mientras dura.
        val access = Intent.FLAG_GRANT_READ_URI_PERMISSION or if (importing) 0 else Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val kept = runCatching { contentResolver.takePersistableUriPermission(job.uri, access) }.isSuccess
        val ticker = scope.launch {
            while (true) {
                delay(1000)
                notificationManager()?.notify(NOTIFICATION_ID, notification())
            }
        }
        var ok = false
        val message = try {
            val text = when (job) {
                is BackupJob.Export -> Backup.export(app, job)
                is BackupJob.Import -> Backup.import(app, job)
            }
            ok = true
            text
        } catch (_: CancellationException) {
            if (importing) "Importación cancelada. Lo que ya se copió se queda." else "Exportación cancelada."
        } catch (e: Exception) {
            explain(e, importing)
        } catch (_: OutOfMemoryError) {
            "No hay memoria suficiente para esta copia."
        }
        ticker.cancel()
        if (kept) runCatching { contentResolver.releasePersistableUriPermission(job.uri, access) }
        Backup.finish(importing, ok, message)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notificationManager()?.notify(RESULT_ID, result(importing, ok, message))
        stopSelf()
    }

    private fun explain(e: Exception, importing: Boolean): String {
        val full = generateSequence<Throwable>(e) { it.cause }.any { it is ErrnoException && it.errno == OsConstants.ENOSPC }
        return when {
            full -> "No queda espacio en el teléfono."
            e is BackupFormatException -> "${e.message}."
            importing && (e is ZipException || e is java.io.EOFException) -> "La copia está incompleta o dañada. Se ha importado lo que se pudo leer."
            else -> "${if (importing) "No se pudo importar" else "No se pudo exportar"}: ${e.message ?: "error desconocido"}."
        }
    }

    /** Android limita estos servicios a unas horas al día. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        work?.cancel()
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        super.onDestroy()
    }

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        notificationManager()?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Importar y exportar", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
    }

    private fun builder(title: String) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_auto_notif)
        .setContentTitle(title)
        .setSilent(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )

    private fun notification(): Notification {
        val state = Backup.state.value as? BackupState.Running
        val percent = state?.takeIf { it.total > 0 }?.let { (it.done * 100 / it.total).toInt().coerceIn(0, 100) }
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, BackupService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return builder(if (state?.importing == true) "Importando la copia" else "Exportando la copia")
            .setContentText(percent?.let { "$it %" })
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .addAction(0, "Cancelar", cancel)
            .build()
    }

    private fun result(importing: Boolean, ok: Boolean, message: String): Notification {
        val title = when {
            !ok -> if (importing) "Importación sin terminar" else "Exportación sin terminar"
            importing -> "Copia importada"
            else -> "Copia exportada"
        }
        return builder(title).setContentText(message).setStyle(NotificationCompat.BigTextStyle().bigText(message)).setAutoCancel(true).build()
    }

    companion object {
        const val ACTION_CANCEL = "com.xly.u_8th.backup.CANCEL"
        private const val CHANNEL_ID = "backup"
        private const val NOTIFICATION_ID = 0x8E8
        internal const val RESULT_ID = 0x8E9
        private const val MAX_WAKE_MS = 6 * 60 * 60 * 1000L
    }
}
