package com.xly.u_8th.ui.components

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.xly.u_8th.remote.PairQr
import com.xly.u_8th.remote.RemoteAccess
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import kotlinx.coroutines.delay

/**
 * Activa el servidor para usar la biblioteca desde el navegador del
 * ordenador: muestra la dirección, el PIN de emparejamiento y, si hace
 * falta, pide quitar la optimización de batería (algunos fabricantes cortan
 * la red con la pantalla apagada).
 */
@Composable
fun RemoteAccessDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val aura = animatedAura()
    val accent = EighthTheme.accent(aura)
    val state by RemoteAccess.state.collectAsStateWithLifecycle()
    var batteryOk by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var copied by remember { mutableStateOf(false) }
    var qrMessage by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
            batteryOk = isIgnoringBatteryOptimizations(context)
        }
    }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .glassPopup()
                .padding(start = 20.dp, top = 22.dp, end = 20.dp, bottom = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(aura.copy(alpha = 0.14f))
                        .border(BorderStroke(0.8.dp, aura.copy(alpha = 0.16f)), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Computer, null, tint = aura, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "Acceso desde el ordenador",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                    color = EighthTheme.TextPrimary,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                if (state.running) {
                    "Abre esta dirección en el navegador de un ordenador conectado a la misma WiFi. Funciona con la pantalla apagada."
                } else {
                    "Escucha tu música desde el navegador del Mac o PC, por WiFi y sin cables. El móvil sirve los archivos; nada sale de tu red."
                },
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = EighthTheme.TextSecondary,
            )

            if (state.running) {
                Spacer(Modifier.height(16.dp))
                val url = state.url
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(EighthTheme.RadiusM))
                        .clickable(enabled = url != null) {
                            copyToClipboard(context, url.orEmpty())
                            copied = true
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Dirección", fontSize = 11.sp, color = EighthTheme.TextTertiary)
                        Text(
                            url?.removePrefix("http://") ?: "Conéctate a una red WiFi",
                            fontSize = if (url != null) 18.sp else 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (url != null) EighthTheme.TextPrimary else EighthTheme.Danger,
                        )
                    }
                    if (url != null) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = "Copiar",
                            tint = if (copied) accent else EighthTheme.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(EighthTheme.RadiusM))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("PIN de emparejamiento", fontSize = 11.sp, color = EighthTheme.TextTertiary)
                        Text(
                            state.pin.chunked(3).joinToString(" "),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 2.sp,
                            color = accent,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                PillButton(
                    "Escanear QR del navegador",
                    icon = Icons.Rounded.QrCodeScanner,
                    onClick = { scanPairQr(context) { qrMessage = it } },
                    modifier = Modifier.fillMaxWidth(),
                )
                qrMessage?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 12.sp, lineHeight = 16.sp, color = EighthTheme.TextSecondary)
                }
                Spacer(Modifier.height(10.dp))
                val activity = when {
                    state.lastActivityMs == 0L -> null
                    now - state.lastActivityMs < 15_000 -> "En uso ahora"
                    else -> "Último uso hace ${formatAgo(now - state.lastActivityMs)}"
                }
                Text(
                    buildString {
                        append(
                            when (state.pairedCount) {
                                0 -> "Ningún navegador emparejado"
                                1 -> "1 navegador emparejado"
                                else -> "${state.pairedCount} navegadores emparejados"
                            },
                        )
                        if (activity != null) append(" · ").append(activity)
                    },
                    fontSize = 12.sp,
                    color = EighthTheme.TextTertiary,
                )
                if (state.linked) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Sonando en el ordenador: el móvil está en silencio",
                        fontSize = 12.sp,
                        color = accent,
                    )
                }
                if (!batteryOk) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Para que no se corte con la pantalla apagada, permite que 8th funcione sin restricciones de batería.",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = EighthTheme.TextSecondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    PillButton("Permitir en segundo plano", onClick = { requestIgnoreBatteryOptimizations(context) })
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.running && state.pairedCount > 0) {
                    Text(
                        "Olvidar navegadores",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = EighthTheme.Danger,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { RemoteAccess.revokeAll(context) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                    )
                    Spacer(Modifier.weight(1f))
                }
                if (state.running) {
                    PillButton("Desactivar", onClick = { RemoteAccess.stop(context) })
                } else {
                    PillButton("Cerrar", onClick = onDismiss)
                    Spacer(Modifier.width(8.dp))
                    PillButton("Activar", onClick = { RemoteAccess.start(context) }, primary = true)
                }
            }
            state.error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 12.sp, color = EighthTheme.Danger)
            }
        }
    }
}

/**
 * Lector de QR de Google Play services (sin permiso de cámara): aprueba el
 * navegador que enseña el QR y cuenta en [onMessage] cómo ha ido.
 */
private fun scanPairQr(context: Context, onMessage: (String) -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
    GmsBarcodeScanning.getClient(context, options).startScan()
        .addOnSuccessListener { barcode ->
            val code = PairQr.codeFrom(barcode.rawValue)
            onMessage(
                when {
                    code == null -> "Ese QR no es de 8th. Escanea el que sale en el navegador."
                    RemoteAccess.approveQr(code) -> "Navegador emparejado"
                    else -> "El QR ha caducado: recarga la página en el navegador."
                },
            )
        }
        .addOnFailureListener {
            onMessage("No se pudo abrir el lector de QR. Usa el PIN.")
        }
}

/** Confirmación al abrir un QR de la web con la cámara del sistema (enlace eighth://pair). */
@Composable
fun PairQrConfirm() {
    val code by RemoteAccess.pendingQr.collectAsStateWithLifecycle()
    val c = code ?: return
    val info = remember(c) { RemoteAccess.qrInfo(c) }
    val dismiss = { RemoteAccess.pendingQr.value = null }
    Dialog(onDismissRequest = dismiss) {
        Column(
            Modifier
                .glassPopup()
                .padding(start = 20.dp, top = 22.dp, end = 20.dp, bottom = 14.dp),
        ) {
            Text(
                if (info != null) "¿Emparejar este navegador?" else "QR caducado",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = EighthTheme.TextPrimary,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                if (info != null) {
                    "Podrá usar tu biblioteca desde ${browserName(info.agent)} (${info.remote}). Acepta solo si es tu ordenador."
                } else {
                    "Recarga la página en el navegador y vuelve a escanear el QR. El acceso desde el ordenador tiene que estar activado."
                },
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = EighthTheme.TextSecondary,
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (info != null) {
                    PillButton("Cancelar", onClick = dismiss)
                    Spacer(Modifier.width(8.dp))
                    PillButton("Emparejar", primary = true, onClick = {
                        RemoteAccess.approveQr(c)
                        dismiss()
                    })
                } else {
                    PillButton("Cerrar", onClick = dismiss)
                }
            }
        }
    }
}

/** "Chrome en macOS" a partir del User-Agent; lo justo para reconocerlo. */
internal fun browserName(agent: String): String {
    val browser = when {
        "Edg/" in agent -> "Edge"
        "OPR/" in agent -> "Opera"
        "Firefox/" in agent -> "Firefox"
        "Chrome/" in agent -> "Chrome"
        "Safari/" in agent -> "Safari"
        else -> "un navegador"
    }
    val os = when {
        "Mac OS X" in agent || "Macintosh" in agent -> " en macOS"
        "Windows" in agent -> " en Windows"
        "CrOS" in agent -> " en ChromeOS"
        "Linux" in agent && "Android" !in agent -> " en Linux"
        else -> ""
    }
    return browser + os
}

private fun formatAgo(ms: Long): String {
    val min = ms / 60_000
    return when {
        min < 1 -> "unos segundos"
        min < 60 -> "$min min"
        else -> "${min / 60} h"
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("8th", text))
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(PowerManager::class.java) ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

@SuppressLint("BatteryLife")
private fun requestIgnoreBatteryOptimizations(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())
    try {
        context.startActivity(direct)
    } catch (_: Exception) {
        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }
}
