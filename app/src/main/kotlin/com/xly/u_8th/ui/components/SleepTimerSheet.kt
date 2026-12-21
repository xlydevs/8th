package com.xly.u_8th.ui.components

import android.os.SystemClock
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xly.u_8th.playback.SleepTimer
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import kotlinx.coroutines.delay

private val MINUTES = listOf(15, 30, 45, 60, 90)

/** "Se para en 12 min", "Se para al acabar la canción" o null si está apagado. */
@Composable
fun sleepTimerLabel(): String? {
    val timer by SleepTimer.state.collectAsStateWithLifecycle()
    val label by produceState(labelOf(timer), timer) {
        while (true) {
            value = labelOf(timer)
            if (timer !is SleepTimer.At) break
            delay(1000)
        }
    }
    return label
}

private fun labelOf(timer: SleepTimer): String? = when (timer) {
    SleepTimer.Off -> null
    SleepTimer.EndOfSong -> "Se para al acabar la canción"
    is SleepTimer.At -> {
        val seconds = ((timer.endsAt - SystemClock.elapsedRealtime()) / 1000).coerceAtLeast(0)
        if (seconds < 60) "Se para en $seconds s" else "Se para en ${(seconds + 59) / 60} min"
    }
}

/** Elige cuándo se para la música. */
@Composable
fun SleepTimerSheet(onDismiss: () -> Unit) {
    val timer by SleepTimer.state.collectAsStateWithLifecycle()
    val accent = EighthTheme.accent(animatedAura())
    fun choose(action: () -> Unit) {
        action()
        onDismiss()
    }
    ActionSheet(onDismiss) {
        ActionSheetHeader(
            title = "Temporizador",
            subtitle = sleepTimerLabel() ?: "La música se para sola",
            art = { TintedIconBadge(Icons.Rounded.Bedtime, animatedAura()) },
        )
        if (timer != SleepTimer.Off) {
            ActionGroup {
                ActionRow(Icons.Rounded.TimerOff, "Desactivar", { choose { SleepTimer.set(SleepTimer.Off) } }, destructive = true)
            }
        }
        ActionGroup {
            ActionRow(
                Icons.Rounded.MusicNote,
                "Al acabar la canción",
                { choose { SleepTimer.set(SleepTimer.EndOfSong) } },
                trailing = if (timer == SleepTimer.EndOfSong) {
                    { Icon(Icons.Rounded.Check, "Activo", tint = accent, modifier = Modifier.size(20.dp)) }
                } else {
                    null
                },
            )
            for (minutes in MINUTES) {
                ActionDivider()
                ActionRow(
                    Icons.Rounded.Timer,
                    if (minutes == 60) "1 hora" else if (minutes == 90) "1 hora y media" else "$minutes minutos",
                    { choose { SleepTimer.inMinutes(minutes) } },
                )
            }
        }
    }
}
