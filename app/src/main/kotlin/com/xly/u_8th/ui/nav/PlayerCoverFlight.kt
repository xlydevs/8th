package com.xly.u_8th.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xly.u_8th.playback.PlayerBus
import com.xly.u_8th.ui.components.FlyingArt
import com.xly.u_8th.ui.components.MiniArtSize
import com.xly.u_8th.ui.components.rememberArtBitmap
import com.xly.u_8th.ui.components.rememberWithCatalogArt
import com.xly.u_8th.ui.screens.fullplayer.PLAYER_COVER
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura

/**
 * La portada entre el mini player y el reproductor: una sola que crece y
 * sube con [PlayerExpansion.fraction], también bajo el dedo. Va por encima
 * de la tarjeta que se estira, y las dos portadas de los extremos no se ven
 * mientras tanto. [main] y [player]: las pantallas, medidas por dentro de
 * sus capas, para apuntar a donde las portadas quedan en reposo.
 */
@Composable
internal fun PlayerCoverFlight(
    expansion: PlayerExpansion,
    main: () -> LayoutCoordinates?,
    player: () -> LayoutCoordinates?,
) {
    val queue by PlayerBus.queue.collectAsStateWithLifecycle()
    val index by PlayerBus.queueIndex.collectAsStateWithLifecycle()
    val playing by PlayerBus.playing.collectAsStateWithLifecycle()
    val art = queue.getOrNull(index)?.rememberWithCatalogArt()?.albumArt
    val thumb = rememberArtBitmap(art, MiniArtSize)
    val large = rememberArtBitmap(art, PLAYER_COVER)
    val aura = animatedAura()
    Box(
        Modifier
            .size(PLAYER_COVER)
            .graphicsLayer {
                val f = expansion.fraction.value
                val from = main()?.let { expansion.miniCover.within(it) }
                val to = player()?.let { expansion.playerCover.within(it) }
                if (!expansion.coverFlying() || from == null || to == null) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val scale = lerp(from.width, to.width, f) / size.width
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
                translationX = lerp(from.left, to.left, f)
                translationY = lerp(from.top, to.top, f)
                val radius = lerp(
                    expansion.miniCover.radius.toPx(),
                    expansion.playerCover.radius.toPx() * expansion.playerCover.scale(to),
                    f,
                )
                shape = RoundedCornerShape(radius / scale)
                clip = true
                // Llega con la sombra de la del reproductor.
                shadowElevation = (if (playing) 24.dp else 10.dp).toPx() * f
                ambientShadowColor = aura
                spotShadowColor = aura
            }
            .background(EighthTheme.GlassSurfaceLight),
        contentAlignment = Alignment.Center,
    ) {
        FlyingArt(thumb, large, PLAYER_COVER) { expansion.fraction.value }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = expansion.fraction.value.coerceIn(0f, 1f) }
                .border(0.6.dp, EighthTheme.GlassBorderStrong, RoundedCornerShape(EighthTheme.RadiusXL)),
        )
    }
}
