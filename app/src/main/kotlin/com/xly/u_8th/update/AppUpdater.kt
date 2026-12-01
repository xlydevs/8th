package com.xly.u_8th.update

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import com.xly.u_8th.BuildConfig
import com.xly.u_8th.data.LyricsHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** Una versión publicada en GitHub Releases. */
data class UpdateInfo(val version: String, val notes: String, val apkUrl: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class Failed(val info: UpdateInfo, val message: String) : UpdateState
}

/**
 * Aviso de versión nueva: al abrir la app pregunta a GitHub por la última
 * release; si es más nueva que la instalada y el usuario no la ha
 * descartado, la UI muestra el diálogo. "Actualizar" descarga `8th.apk` a la
 * caché y abre el instalador de Android (que pide permiso la primera vez).
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val PREFS = "updates"
    private const val KEY_DISMISSED = "dismissed_version"
    private const val APK_NAME = "8th.apk"

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** La descarga (~70 MB) no cabe en el callTimeout de 45 s de las letras. */
    private val downloadClient by lazy {
        LyricsHttp.DefaultClient.newBuilder()
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .build()
    }

    val enabled: Boolean get() = !BuildConfig.DEBUG || BuildConfig.FORCE_UPDATE_CHECK

    /** Comprueba una vez; sin red o sin release nueva no hace nada. */
    suspend fun check(context: Context) {
        if (!enabled || _state.value != UpdateState.Idle) return
        val info = withContext(Dispatchers.IO) {
            runCatching { fetchLatest() }.onFailure { Log.w(TAG, "check failed", it) }.getOrNull()
        } ?: return
        if (!Versions.isNewer(info.version, BuildConfig.VERSION_NAME)) return
        if (prefs(context).getString(KEY_DISMISSED, null) == info.version) return
        _state.value = UpdateState.Available(info)
    }

    /** "Más tarde": no vuelve a avisar de esta versión, sí de la siguiente. */
    fun dismiss(context: Context) {
        val info = currentInfo() ?: return
        prefs(context).edit().putString(KEY_DISMISSED, info.version).apply()
        _state.value = UpdateState.Idle
    }

    suspend fun downloadAndInstall(context: Context) {
        val info = currentInfo() ?: return
        _state.value = UpdateState.Downloading(info, 0f)
        val file = withContext(Dispatchers.IO) {
            runCatching { download(context, info) }
                .onFailure { Log.w(TAG, "download failed", it) }
                .getOrNull()
        }
        if (file == null) {
            _state.value = UpdateState.Failed(info, "No se pudo descargar. Comprueba la conexión.")
            return
        }
        // Vuelve a "disponible": si el usuario cancela el instalador, puede
        // reintentarlo sin descargar otra vez (la APK sigue en la caché).
        _state.value = UpdateState.Available(info)
        install(context, file)
    }

    private fun currentInfo(): UpdateInfo? = when (val s = _state.value) {
        is UpdateState.Available -> s.info
        is UpdateState.Downloading -> s.info
        is UpdateState.Failed -> s.info
        UpdateState.Idle -> null
    }

    private fun fetchLatest(): UpdateInfo? {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        LyricsHttp.DefaultClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return parseRelease(response.body?.string() ?: return null)
        }
    }

    internal fun parseRelease(json: String): UpdateInfo? {
        val root = JSONObject(json)
        if (root.optBoolean("draft") || root.optBoolean("prerelease")) return null
        val version = root.optString("tag_name").removePrefix("v").ifBlank { return null }
        val assets = root.optJSONArray("assets") ?: return null
        val apkUrl = (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name") == APK_NAME }
            ?.optString("browser_download_url")
            ?.ifBlank { null }
            ?: return null
        return UpdateInfo(version, root.optString("body").trim(), apkUrl)
    }

    private fun download(context: Context, info: UpdateInfo): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "8th-${info.version}.apk")
        // Quita APKs de versiones anteriores.
        dir.listFiles()?.filter { it != target }?.forEach { it.delete() }
        val partial = File(dir, target.name + ".part")
        val request = Request.Builder().url(info.apkUrl).build()
        downloadClient.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = checkNotNull(response.body)
            val total = body.contentLength()
            body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastShown = 0f
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (total > 0) {
                            val p = done.toFloat() / total
                            if (p - lastShown >= 0.01f) {
                                lastShown = p
                                _state.value = UpdateState.Downloading(info, p)
                            }
                        }
                    }
                }
            }
        }
        check(partial.renameTo(target)) { "rename failed" }
        return target
    }

    private fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Comparación de versiones "1.2.3" (sin prefijo v; lo que no es número cuenta 0). */
object Versions {
    fun isNewer(remote: String, current: String): Boolean {
        val r = parts(remote)
        val c = parts(current)
        for (i in 0 until maxOf(r.size, c.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = c.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
}
