package com.xly.u_8th.remote

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.xly.u_8th.MainActivity
import com.xly.u_8th.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.Inet4Address

/** Estado del acceso desde el ordenador, para la UI de la app. */
data class RemoteAccessState(
    val running: Boolean = false,
    /** `http://ip:puerto`, o null sin WiFi. */
    val url: String? = null,
    val pin: String = "",
    val pairedCount: Int = 0,
    /** Última petición de un navegador emparejado (epoch ms), 0 = ninguna. */
    val lastActivityMs: Long = 0,
    /** Un navegador vinculado reproduce: el móvil sigue en silencio. */
    val linked: Boolean = false,
    val error: String? = null,
)

object RemoteAccess {
    private val _state = MutableStateFlow(RemoteAccessState())
    val state: StateFlow<RemoteAccessState> = _state

    /** Emparejamiento del servidor en marcha (null: apagado). */
    @Volatile
    internal var auth: RemoteAuth? = null

    /** Código de un enlace `eighth://pair` abierto desde fuera, a confirmar. */
    val pendingQr = MutableStateFlow<String?>(null)

    fun qrInfo(code: String): RemoteAuth.QrInfo? = auth?.qrInfo(code)

    /** Aprueba el navegador que enseña el QR [code]; false si caducó o el acceso está apagado. */
    fun approveQr(code: String): Boolean {
        val a = auth ?: return false
        if (!a.approveQr(code)) return false
        update { it.copy(pairedCount = a.pairedCount) }
        return true
    }

    internal fun update(block: (RemoteAccessState) -> RemoteAccessState) {
        _state.value = block(_state.value)
    }

    fun start(context: Context) {
        RemotePrefs(context).enabled = true
        ContextCompat.startForegroundService(context, Intent(context, RemoteAccessService::class.java))
    }

    fun stop(context: Context) {
        RemotePrefs(context).enabled = false
        context.startService(Intent(context, RemoteAccessService::class.java).setAction(RemoteAccessService.ACTION_STOP))
    }

    /** Olvida los navegadores emparejados y cambia el PIN. */
    fun revokeAll(context: Context) {
        RemoteAuth(RemotePrefs(context)).revokeAll()
        val prefs = RemotePrefs(context)
        update { it.copy(pin = prefs.pin.orEmpty(), pairedCount = 0) }
        if (_state.value.running) {
            context.startService(Intent(context, RemoteAccessService::class.java).setAction(RemoteAccessService.ACTION_REFRESH))
        }
    }

    /** Al abrir la app: si el usuario lo dejó activado, se vuelve a encender. */
    fun restoreIfEnabled(context: Context) {
        if (RemotePrefs(context).enabled && !_state.value.running) {
            runCatching { start(context) }
        }
    }
}

/**
 * Servidor de la web en primer plano. Mantiene CPU y WiFi despiertas para
 * que el navegador del ordenador siga funcionando con la pantalla del móvil
 * apagada; la notificación permanente avisa de ello y permite detenerlo.
 */
class RemoteAccessService : Service() {

    private var server: HttpServer? = null
    private var auth: RemoteAuth? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var lastActivityPublish = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                RemotePrefs(this).enabled = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                if (server != null) refreshState()
                return START_STICKY
            }
        }
        startInForeground()
        if (server == null) startServer()
        return START_STICKY
    }

    private fun startInForeground() {
        ensureChannel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
    }

    private fun startServer() {
        val prefs = RemotePrefs(this)
        val auth = RemoteAuth(prefs).also { auth = it }
        RemoteAccess.auth = auth
        val backend = AndroidRemoteBackend(this) { onClientActivity() }
        val api = RemoteApi(backend, auth)
        val http = HttpServer(api::handle)
        try {
            http.start(PORTS)
        } catch (e: Exception) {
            RemoteAccess.update { it.copy(running = false, error = "No se pudo abrir el puerto") }
            stopSelf()
            return
        }
        server = http
        RemotePlayback.startWatching()
        acquireLocks()
        watchNetwork()
        refreshState()
    }

    private fun onClientActivity() {
        val now = System.currentTimeMillis()
        // Una actualización de estado por segundo basta (cada portada es una petición).
        if (now - lastActivityPublish < 1000) return
        lastActivityPublish = now
        RemoteAccess.update { it.copy(lastActivityMs = now, pairedCount = auth?.pairedCount ?: it.pairedCount) }
    }

    private fun refreshState() {
        val port = server?.port ?: return
        val ip = wifiIpv4()
        val pin = auth?.pin.orEmpty()
        RemoteAccess.update {
            it.copy(
                running = true,
                url = ip?.let { a -> "http://$a:$port" },
                pin = pin,
                pairedCount = auth?.pairedCount ?: 0,
                error = null,
            )
        }
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification())
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireLocks() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "8th:remote")?.apply {
            setReferenceCounted(false)
            acquire()
        }
        val wm = applicationContext.getSystemService(WifiManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wm?.createWifiLock(mode, "8th:remote")?.apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun watchNetwork() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refreshState()
            override fun onLost(network: Network) = refreshState()
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) = refreshState()
        }
        runCatching { cm.registerDefaultNetworkCallback(cb) }.onSuccess { networkCallback = cb }
    }

    /** IPv4 de la WiFi (o Ethernet); null si el móvil solo tiene datos. */
    private fun wifiIpv4(): String? {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return null
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) continue
            val lp = cm.getLinkProperties(network) ?: continue
            lp.linkAddresses.firstOrNull { it.address is Inet4Address && !it.address.isLoopbackAddress }
                ?.let { return it.address.hostAddress }
        }
        return null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Acceso desde el ordenador", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Aviso mientras la biblioteca está disponible en la red WiFi"
                setShowBadge(false)
            },
        )
    }

    private fun buildNotification(): Notification {
        val state = RemoteAccess.state.value
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, RemoteAccessService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = when {
            server == null -> "Iniciando…"
            state.url == null -> "Conéctate a una red WiFi"
            else -> "${state.url.removePrefix("http://")} · PIN ${state.pin}"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_auto_notif)
            .setContentTitle("Biblioteca disponible en la WiFi")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Detener", stop)
            .build()
    }

    override fun onDestroy() {
        RemotePlayback.stopWatching()
        server?.stop()
        server = null
        RemoteAccess.auth = null
        networkCallback?.let { cb ->
            runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
        RemoteAccess.update { it.copy(running = false, url = null) }
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.xly.u_8th.remote.STOP"
        const val ACTION_REFRESH = "com.xly.u_8th.remote.REFRESH"
        private const val CHANNEL_ID = "remote_access"
        private const val NOTIFICATION_ID = 0x8E7
        /** Puerto fijo para poder guardar la dirección en favoritos. */
        val PORTS = 8008..8018
    }
}
