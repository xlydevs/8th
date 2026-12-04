package com.xly.u_8th.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.xly.u_8th.data.LyricsHttp
import com.xly.u_8th.download.LibraryMatch
import com.xly.u_8th.download.MusicResult
import com.xly.u_8th.download.MusicSearch
import com.xly.u_8th.download.SearchKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xly.u_8th.download.DownloadItem
import com.xly.u_8th.download.DownloadJob
import com.xly.u_8th.download.DownloadStatus
import com.xly.u_8th.download.Downloads
import com.xly.u_8th.download.ItemState
import com.xly.u_8th.download.YoutubeUrls
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import kotlinx.coroutines.delay

private val Success = Color(0xFF66BB6A)

/** Lo que se ve debajo del buscador. */
private sealed interface SearchState {
    data object Idle : SearchState
    data class Loading(val previous: List<MusicResult>) : SearchState
    data class Done(val results: List<MusicResult>) : SearchState
    data object Failed : SearchState
}

/**
 * Descargador: busca en YouTube Music (canciones o álbumes) y baja con un
 * toque; pegar un enlace de YouTube sigue funcionando. Sin búsqueda se ve
 * la cola: cada enlace con su avance, desplegable canción a canción, y
 * cancelar o reintentar tanto el enlace como cada canción.
 *
 * [libraryKeys] son las claves de [LibraryMatch] de las canciones (y
 * "álbum|artista" de los álbumes) que ya hay en la biblioteca.
 */
@Composable
fun DownloadSheet(
    status: DownloadStatus,
    folderReady: Boolean,
    libraryKeys: Set<String>,
    onPickFolder: () -> Unit,
    onDownload: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = EighthTheme.accent(animatedAura())
    val context = LocalContext.current
    var text by remember { mutableStateOf(YoutubeUrls.extract(clipboardText(context)).orEmpty()) }
    var kind by rememberSaveable { mutableStateOf(SearchKind.ALBUMS) }
    var state by remember { mutableStateOf<SearchState>(SearchState.Idle) }
    var attempt by remember { mutableIntStateOf(0) }
    val cache = remember { HashMap<Pair<String, SearchKind>, List<MusicResult>>() }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val url = YoutubeUrls.extract(text)
    val query = text.trim()

    LaunchedEffect(Unit) {
        if (text.isEmpty() && status.jobs.isEmpty()) {
            // La hoja tarda en tener foco: sin la espera no sale el teclado.
            delay(250)
            focus.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(query, kind, attempt, url) {
        if (query.isEmpty() || url != null) {
            state = SearchState.Idle
            return@LaunchedEffect
        }
        cache[query to kind]?.let {
            state = SearchState.Done(it)
            return@LaunchedEffect
        }
        // Espera a que se deje de teclear.
        delay(350)
        state = SearchState.Loading((state as? SearchState.Done)?.results ?: (state as? SearchState.Loading)?.previous.orEmpty())
        state = try {
            SearchState.Done(MusicSearch.search(query, kind).also { cache[query to kind] = it })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            SearchState.Failed
        }
    }

    fun download(target: String) {
        onDownload(target)
        keyboard?.hide()
    }

    GlassBottomSheet(onDismiss = onDismiss, heightFraction = 1f) {
        Text(
            "Descargar",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = EighthTheme.TextPrimary,
        )
        Text(
            if (folderReady) "MP3 con portada y datos, en tu carpeta de música"
            else "Para guardar canciones, vuelve a elegir tu carpeta de música y dale permiso",
            fontSize = 13.sp,
            color = if (folderReady) EighthTheme.TextSecondary else EighthTheme.Danger,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!folderReady) {
            Spacer(Modifier.height(10.dp))
            PillButton("Dar permiso", onPickFolder, Modifier.fillMaxWidth(), primary = true)
        }
        Spacer(Modifier.height(12.dp))
        SearchField(
            text = text,
            onText = { text = it },
            accent = accent,
            focus = focus,
            onSearch = {
                if (url != null && folderReady) {
                    download(url)
                    text = ""
                } else {
                    keyboard?.hide()
                }
            },
            onPaste = { text = clipboardText(context).orEmpty().trim() },
        )
        when {
            url != null -> {
                Spacer(Modifier.height(12.dp))
                LinkCard(url, enabled = folderReady) {
                    download(url)
                    text = ""
                }
                Spacer(Modifier.weight(1f))
            }
            query.isNotEmpty() -> {
                Spacer(Modifier.height(10.dp))
                // Álbumes primero: lo normal es bajar el disco entero.
                val tabs = listOf(SearchKind.ALBUMS, SearchKind.SONGS)
                SegmentedChoice(listOf("Álbumes", "Canciones"), tabs.indexOf(kind)) { kind = tabs[it] }
                Spacer(Modifier.height(6.dp))
                Results(
                    state = state,
                    jobs = status.jobs,
                    libraryKeys = libraryKeys,
                    accent = accent,
                    canDownload = folderReady,
                    onDownload = ::download,
                    onRetrySearch = { attempt++ },
                    modifier = Modifier.weight(1f),
                )
                if (status.running) {
                    QueueStrip(status, accent) { text = "" }
                }
            }
            status.jobs.isNotEmpty() -> QueueList(status, accent, onCancelDownload, Modifier.weight(1f))
            else -> EmptyHint(Modifier.weight(1f))
        }
        Spacer(Modifier.navigationBarsPadding().imePadding().height(8.dp))
    }
}

@Composable
private fun SearchField(
    text: String,
    onText: (String) -> Unit,
    accent: Color,
    focus: FocusRequester,
    onSearch: () -> Unit,
    onPaste: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .glass()
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = EighthTheme.TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = text,
            onValueChange = onText,
            singleLine = true,
            textStyle = TextStyle(fontSize = 15.sp, color = EighthTheme.TextPrimary),
            cursorBrush = SolidColor(accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(vertical = 12.dp)) {
                    if (text.isEmpty()) {
                        Text(
                            "Busca en YouTube Music o pega un enlace",
                            fontSize = 15.sp,
                            color = EighthTheme.TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
            modifier = Modifier
                .weight(1f)
                .focusRequester(focus),
        )
        GlassIconButton(
            icon = if (text.isEmpty()) Icons.Rounded.ContentPaste else Icons.Rounded.Close,
            contentDescription = if (text.isEmpty()) "Pegar" else "Limpiar",
            onClick = { if (text.isEmpty()) onPaste() else onText("") },
            iconSize = 19.dp,
            tint = EighthTheme.TextSecondary,
            plain = true,
        )
    }
}

/** Enlace pegado: una tarjeta con lo que se va a bajar y el botón. */
@Composable
private fun LinkCard(url: String, enabled: Boolean, onDownload: () -> Unit) {
    val single = YoutubeUrls.isSingleTrack(url)
    Row(
        Modifier
            .fillMaxWidth()
            .glassCard()
            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (single) Icons.Rounded.MusicNote else Icons.Rounded.Album,
            null,
            tint = EighthTheme.TextSecondary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    single -> "Canción de YouTube"
                    YoutubeUrls.isMusicAlbum(url) -> "Álbum de YouTube Music"
                    else -> "Lista de YouTube"
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = EighthTheme.TextPrimary,
            )
            Text(
                url.substringAfter("://"),
                fontSize = 12.sp,
                color = EighthTheme.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        DownloadCircle(enabled = enabled, primary = true, onClick = onDownload)
    }
}

@Composable
private fun Results(
    state: SearchState,
    jobs: List<DownloadJob>,
    libraryKeys: Set<String>,
    accent: Color,
    canDownload: Boolean,
    onDownload: (String) -> Unit,
    onRetrySearch: () -> Unit,
    modifier: Modifier,
) {
    val results = when (state) {
        is SearchState.Done -> state.results
        is SearchState.Loading -> state.previous
        else -> emptyList()
    }
    Box(modifier.fillMaxWidth()) {
        when {
            state is SearchState.Failed -> Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("No se pudo buscar", color = EighthTheme.TextSecondary, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                PillButton("Reintentar", onRetrySearch, icon = Icons.Rounded.Refresh)
            }
            state is SearchState.Done && results.isEmpty() ->
                Text("Sin resultados", color = EighthTheme.TextSecondary, fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
            results.isEmpty() -> CircularProgressIndicator(
                color = accent,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(28.dp).align(Alignment.Center),
            )
            else -> LazyColumn(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (state is SearchState.Loading) 0.5f else 1f },
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(results, key = { it.kind.name + it.id }) { r ->
                    val inLibrary = when (r.kind) {
                        SearchKind.SONGS -> LibraryMatch.key(r.title, r.artist) in libraryKeys
                        SearchKind.ALBUMS -> "album:" + LibraryMatch.key(r.title, r.artist) in libraryKeys
                    }
                    ResultRow(
                        result = r,
                        job = jobs.lastOrNull { it.url == r.url },
                        inLibrary = inLibrary,
                        accent = accent,
                        canDownload = canDownload,
                        onDownload = { onDownload(r.url) },
                    )
                }
            }
        }
        if (state is SearchState.Loading && results.isNotEmpty()) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
                color = accent,
                trackColor = Color.Transparent,
            )
        }
    }
}

@Composable
private fun ResultRow(
    result: MusicResult,
    job: DownloadJob?,
    inLibrary: Boolean,
    accent: Color,
    canDownload: Boolean,
    onDownload: () -> Unit,
) {
    val context = LocalContext.current
    val isAlbum = result.kind == SearchKind.ALBUMS
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(EighthTheme.RadiusM))
            .clickable(enabled = job == null && !inLibrary && canDownload, onClick = onDownload)
            .heightIn(min = 60.dp)
            .padding(start = 2.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteThumb(result.thumbnail, size = 48.dp, fallback = if (isAlbum) Icons.Rounded.Album else Icons.Rounded.MusicNote)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                result.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.2).sp,
                color = EighthTheme.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (inLibrary && job == null) {
                    Text(if (isAlbum) "Ya lo tienes · " else "Ya la tienes · ", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Success, maxLines = 1)
                }
                Text(
                    resultSubtitle(result, job),
                    fontSize = 13.sp,
                    color = if (job != null && !job.active && (job.error != null || job.failed > 0)) EighthTheme.Danger else EighthTheme.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        when {
            // Ya en la biblioteca: no se vuelve a bajar.
            job == null && inLibrary -> Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.CheckCircle, "Ya la tienes", tint = Success, modifier = Modifier.size(24.dp))
            }
            job == null -> DownloadCircle(enabled = canDownload, primary = false, onClick = onDownload)
            job.active -> Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable { Downloads.cancelJob(job.id) },
                contentAlignment = Alignment.Center,
            ) {
                val p = if (job.resolving || (job.single && job.items.firstOrNull()?.progress == null)) null else job.progress
                if (p == null) {
                    CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                } else {
                    CircularProgressIndicator(
                        progress = { p },
                        color = accent,
                        trackColor = Color.White.copy(alpha = 0.12f),
                        strokeWidth = 2.5.dp,
                        gapSize = 0.dp,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Icon(Icons.Rounded.Close, "Cancelar", tint = EighthTheme.TextSecondary, modifier = Modifier.size(13.dp))
            }
            job.done > 0 && job.failed == 0 -> Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.CheckCircle, "Guardada", tint = Success, modifier = Modifier.size(24.dp))
            }
            else -> SmallAction(Icons.Rounded.Refresh, "Reintentar") { Downloads.retryJob(context, job.id) }
        }
    }
}

private fun resultSubtitle(r: MusicResult, job: DownloadJob?): String {
    if (job != null) {
        when {
            job.resolving -> return "Leyendo el álbum…"
            job.active && job.single -> return job.items.firstOrNull()?.let(::itemLabel) ?: "En cola"
            job.active -> return "${job.done} de ${job.items.count { it.state != ItemState.CANCELED }}"
            job.error != null -> return job.error
            job.failed > 0 -> return if (job.single) "Falló" else "${job.failed} ${if (job.failed == 1) "falló" else "fallaron"}"
            job.done > 0 -> return if (job.single) "Guardada" else "${job.done} canciones guardadas"
        }
    }
    return when (r.kind) {
        SearchKind.SONGS -> listOfNotNull(r.artist, r.album, r.detail)
        SearchKind.ALBUMS -> listOfNotNull(r.album, r.artist, r.detail)
    }.joinToString(" · ")
}

/** Botón redondo de descarga: claro y sólido en el enlace, de cristal en las filas. */
@Composable
private fun DownloadCircle(enabled: Boolean, primary: Boolean, onClick: () -> Unit) {
    val bg = when {
        !enabled -> Color.White.copy(alpha = 0.06f)
        primary -> EighthTheme.Solid
        else -> Color.White.copy(alpha = 0.09f)
    }
    val fg = when {
        !enabled -> EighthTheme.TextTertiary
        primary -> EighthTheme.OnSolid
        else -> EighthTheme.TextPrimary
    }
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Download, "Descargar", tint = fg, modifier = Modifier.size(20.dp))
    }
}

/** Miniatura de un resultado, bajada de internet y guardada en memoria. */
@Composable
private fun RemoteThumb(url: String?, size: Dp, fallback: ImageVector) {
    val bytes by produceState(RemoteThumbs.peek(url), url) {
        if (value == null && url != null) value = RemoteThumbs.load(url)
    }
    val art = rememberArtBitmap(bytes, targetSize = size)
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(EighthTheme.RadiusS))
            .background(EighthTheme.GlassSurfaceLight),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) {
            Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(fallback, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(size * 0.45f))
        }
    }
}

private object RemoteThumbs {
    private val cache = object : LruCache<String, ByteArray>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray) = value.size
    }

    fun peek(url: String?): ByteArray? = url?.let { cache.get(it) }

    suspend fun load(url: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            LyricsHttp.DefaultClient.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (r.isSuccessful) r.body?.bytes() else null
            }
        }.getOrNull()?.also { cache.put(url, it) }
    }
}

/** Mientras se busca, una franja abajo recuerda que hay descargas en marcha. */
@Composable
private fun QueueStrip(status: DownloadStatus, accent: Color, onShow: () -> Unit) {
    val running = status.jobs.filter { it.active }
    Row(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .glassCard()
            .clickable(onClick = onShow)
            .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            if (running.size == 1) "Descargando 1 enlace" else "Descargando ${running.size} enlaces",
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = EighthTheme.TextPrimary,
            modifier = Modifier.weight(1f),
        )
        Text("Ver cola", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = EighthTheme.TextSecondary)
    }
}

@Composable
private fun EmptyHint(modifier: Modifier) {
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Search, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(10.dp))
        Text("Busca una canción o un álbum", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = EighthTheme.TextSecondary)
        Text("o pega un enlace de YouTube", fontSize = 13.sp, color = EighthTheme.TextTertiary)
    }
}

/** La cola de descargas: lo más reciente arriba. */
@Composable
private fun QueueList(status: DownloadStatus, accent: Color, onCancelAll: () -> Unit, modifier: Modifier) {
    var expanded by remember { mutableStateOf(setOf<Long>()) }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "COLA",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
                color = EighthTheme.TextTertiary,
                modifier = Modifier.weight(1f),
            )
            if (status.jobs.any { !it.active }) TextAction("Limpiar") { Downloads.clearFinished() }
            if (status.running) TextAction("Cancelar todo", EighthTheme.Danger) { onCancelAll() }
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 6.dp),
        ) {
            items(status.jobs.asReversed(), key = { it.id }) { job ->
                JobCard(
                    job = job,
                    accent = accent,
                    expanded = job.id in expanded,
                    onToggle = { expanded = if (job.id in expanded) expanded - job.id else expanded + job.id },
                )
            }
        }
    }
}

@Composable
private fun TextAction(label: String, color: Color = EighthTheme.TextSecondary, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun JobCard(job: DownloadJob, accent: Color, expanded: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val retryable = !job.active && (job.error != null || job.items.any { it.state == ItemState.FAILED || it.state == ItemState.CANCELED })
    val canExpand = !job.single && job.items.isNotEmpty()
    Column(
        Modifier
            .fillMaxWidth()
            .glassCard()
            .animateContentSize()
            .clickable(
                enabled = canExpand,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            )
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val (icon, tint) = jobIcon(job, accent)
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (job.single) job.items.firstOrNull()?.title ?: job.title else job.title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = EighthTheme.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    jobSubtitle(job),
                    fontSize = 12.sp,
                    color = if (job.error != null || (!job.active && job.failed > 0)) EighthTheme.Danger else EighthTheme.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when {
                job.active -> SmallAction(Icons.Rounded.Close, "Cancelar") { Downloads.cancelJob(job.id) }
                retryable -> SmallAction(Icons.Rounded.Refresh, "Reintentar") { Downloads.retryJob(context, job.id) }
            }
        }
        if (job.active) {
            Spacer(Modifier.height(8.dp))
            ProgressBar(if (job.resolving || (job.single && job.items.firstOrNull()?.progress == null)) null else job.progress, accent, Modifier.padding(end = 8.dp))
        }
        if (expanded && canExpand) {
            Spacer(Modifier.height(6.dp))
            for (item in job.items) ItemRow(item, accent)
        }
    }
}

@Composable
private fun ItemRow(item: DownloadItem, accent: Color) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            item.index.toString(),
            fontSize = 12.sp,
            color = EighthTheme.TextTertiary,
            modifier = Modifier.width(26.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                fontSize = 13.sp,
                color = if (item.state == ItemState.CANCELED) EighthTheme.TextTertiary else EighthTheme.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.state == ItemState.DOWNLOADING || item.state == ItemState.CONVERTING) {
                Spacer(Modifier.height(3.dp))
                ProgressBar(if (item.state == ItemState.CONVERTING) null else item.progress, accent, Modifier.padding(end = 6.dp))
            } else if (item.state == ItemState.FAILED && item.error != null) {
                Text(item.error, fontSize = 11.sp, color = EighthTheme.Danger, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            itemLabel(item),
            fontSize = 11.5.sp,
            color = when (item.state) {
                ItemState.DONE -> Success
                ItemState.FAILED -> EighthTheme.Danger
                else -> EighthTheme.TextTertiary
            },
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        when {
            item.state.active -> SmallAction(Icons.Rounded.Close, "Cancelar canción") { Downloads.cancelItem(item.id) }
            item.state == ItemState.FAILED || item.state == ItemState.CANCELED ->
                SmallAction(Icons.Rounded.Refresh, "Reintentar canción") { Downloads.retryItem(context, item.id) }
            else -> Spacer(Modifier.width(36.dp))
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = EighthTheme.TextSecondary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ProgressBar(progress: Float?, accent: Color, modifier: Modifier = Modifier) {
    val m = modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
    if (progress == null) {
        LinearProgressIndicator(modifier = m, color = accent, trackColor = Color.White.copy(alpha = 0.12f))
    } else {
        LinearProgressIndicator(
            progress = { progress },
            modifier = m,
            color = accent,
            trackColor = Color.White.copy(alpha = 0.12f),
            drawStopIndicator = {},
            gapSize = 0.dp,
        )
    }
}

private fun jobIcon(job: DownloadJob, accent: Color): Pair<ImageVector, Color> = when {
    job.active -> (if (job.single) Icons.Rounded.MusicNote else Icons.Rounded.Album) to accent
    job.error != null || (job.done == 0 && job.failed > 0) -> Icons.Rounded.ErrorOutline to EighthTheme.Danger
    job.done > 0 -> Icons.Rounded.CheckCircle to Success
    else -> Icons.Rounded.Close to EighthTheme.TextTertiary
}

private fun jobSubtitle(job: DownloadJob): String {
    if (job.resolving) return "Leyendo la lista…"
    job.error?.let { return it }
    val n = job.items.count { it.state != ItemState.CANCELED }
    if (job.single) {
        val item = job.items.firstOrNull() ?: return ""
        return listOfNotNull(item.artist, itemLabel(item).ifEmpty { null }).joinToString(" · ").let {
            if (item.state == ItemState.FAILED) item.error ?: "Falló" else it
        }
    }
    if (job.active) {
        val running = job.items.count { it.state == ItemState.DOWNLOADING || it.state == ItemState.CONVERTING }
        return "${job.done} de $n" + if (running > 0) " · bajando $running" else " · en cola"
    }
    return buildString {
        when {
            job.done == 0 && job.failed == 0 -> append("Cancelada")
            else -> append(if (job.done == 1) "1 canción guardada" else "${job.done} canciones guardadas")
        }
        if (job.failed > 0) append(" · ${job.failed} ${if (job.failed == 1) "falló" else "fallaron"}")
    }
}

private fun itemLabel(item: DownloadItem): String = when (item.state) {
    ItemState.QUEUED -> "En cola"
    ItemState.DOWNLOADING -> item.progress?.let { "${(it * 100).toInt()}%" } ?: "Conectando…"
    ItemState.CONVERTING -> "Convirtiendo…"
    ItemState.DONE -> "Guardada"
    ItemState.FAILED -> "Falló"
    ItemState.CANCELED -> "Cancelada"
}

private fun clipboardText(context: Context): String? = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}.getOrNull()
