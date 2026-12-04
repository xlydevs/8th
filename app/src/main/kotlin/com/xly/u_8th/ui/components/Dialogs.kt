package com.xly.u_8th.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.BuildConfig
import com.xly.u_8th.R
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura

/** Diálogo de información: logo y versión, cifras de la biblioteca y limpieza de caché. */
@Composable
fun InfoDialog(
    songCount: Int,
    albumCount: Int,
    artistCount: Int,
    onClearCache: (onResult: (Int) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onShowNotification: (count: Int) -> Unit,
) {
    val aura = animatedAura()
    GlassDialog(onDismiss) {
        Row(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.logo_disc),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(EighthTheme.RadiusM))
                    .background(aura),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    "8th",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp,
                    color = EighthTheme.TextPrimary,
                )
                Text("Versión ${BuildConfig.VERSION_NAME}", fontSize = 13.sp, color = EighthTheme.TextTertiary)
            }
        }
        Row(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatCard("Artistas", artistCount, Modifier.weight(1f))
            StatCard("Álbumes", albumCount, Modifier.weight(1f))
            StatCard("Canciones", songCount, Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        // Explica QUÉ borra exactamente (antes era un botón misterioso).
        DialogMessage(
            "«Limpiar caché» borra las portadas guardadas en disco; se vuelven a generar solas al navegar. No borra canciones ni letras.",
        )
        DialogButtons(
            confirmLabel = "Entendido",
            confirmEnabled = true,
            onConfirm = onDismiss,
            dismissLabel = "Limpiar caché",
            onDismiss = {
                onClearCache { n ->
                    onDismiss()
                    onShowNotification(n)
                }
            },
        )
    }
}

@Composable
private fun StatCard(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(EighthTheme.RadiusM))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            formatCount(value),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = EighthTheme.TextPrimary,
            maxLines = 1,
        )
        Text(label, fontSize = 12.sp, color = EighthTheme.TextTertiary, maxLines = 1)
    }
}

/** 1799 -> "1.799" (separador de miles español). */
private fun formatCount(n: Int): String = "%,d".format(n).replace(',', '.')
