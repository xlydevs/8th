package com.xly.u_8th.ui.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xly.u_8th.data.CoverChange
import com.xly.u_8th.data.TagChanges
import com.xly.u_8th.data.TagEditor
import com.xly.u_8th.data.TagField
import com.xly.u_8th.data.supportsCover
import com.xly.u_8th.domain.Song
import com.xly.u_8th.ui.MainViewModel
import com.xly.u_8th.ui.theme.EighthTheme
import com.xly.u_8th.ui.theme.animatedAura
import kotlinx.coroutines.launch

/** Qué se edita: una canción o todas las de un álbum. */
class EditTarget(val songs: List<Song>, val name: String, val isAlbum: Boolean)

/** Abre el editor de etiquetas. null (tests, previews) oculta "Editar". */
val LocalEditSongs = staticCompositionLocalOf<((EditTarget) -> Unit)?> { null }

/**
 * Raíz de la edición: abre la hoja y lanza el permiso del sistema cuando
 * los archivos no son de la app.
 */
@Composable
fun TagEditHost(vm: MainViewModel, content: @Composable () -> Unit) {
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var pending by remember { mutableStateOf<TagEditor.WriteRequest?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        pending?.let { vm.onWriteRequestResult(it, result.resultCode == Activity.RESULT_OK) }
        pending = null
    }
    LaunchedEffect(vm) {
        vm.writeRequests.collect { request ->
            pending = request
            launcher.launch(IntentSenderRequest.Builder(request.intentSender).build())
        }
    }
    val open = remember { { target: EditTarget -> editing = target } }
    CompositionLocalProvider(LocalEditSongs provides open, content = content)

    editing?.let { target ->
        EditTagsSheet(vm, target, onDismiss = { editing = null })
    }
}

private val SONG_FIELDS = listOf(
    TagField.TITLE, TagField.ARTIST, TagField.ALBUM, TagField.ALBUM_ARTIST,
    TagField.TRACK, TagField.YEAR, TagField.GENRE,
)
private val ALBUM_FIELDS = listOf(TagField.ALBUM, TagField.ALBUM_ARTIST, TagField.ARTIST, TagField.YEAR, TagField.GENRE)

private fun TagField.label(isAlbum: Boolean): String = when (this) {
    TagField.TITLE -> "Título"
    TagField.ARTIST -> if (isAlbum) "Artista (todas las canciones)" else "Artista"
    TagField.ALBUM -> "Álbum"
    TagField.ALBUM_ARTIST -> "Artista del álbum"
    TagField.YEAR -> "Año"
    TagField.GENRE -> "Género"
    TagField.TRACK -> "Nº de pista"
}

/** Valor común de un campo; null si las canciones no coinciden. */
private class Initial(val value: String, val mixed: Boolean)

@Composable
private fun EditTagsSheet(vm: MainViewModel, target: EditTarget, onDismiss: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val fields = if (target.isAlbum) ALBUM_FIELDS else SONG_FIELDS
    var initial by remember { mutableStateOf<Map<TagField, Initial>?>(null) }
    var coverSupported by remember { mutableStateOf(true) }
    val values = remember { mutableStateMapOf<TagField, String>() }
    var cover by remember { mutableStateOf<CoverChange>(CoverChange.Keep) }
    var coverMenu by remember { mutableStateOf(false) }
    var pickingAlbumCover by remember { mutableStateOf(false) }

    LaunchedEffect(target) {
        val tags = target.songs.map { vm.readTags(it) }
        initial = fields.associateWith { field ->
            val distinct = tags.map { it[field].orEmpty() }.distinct()
            if (distinct.size == 1) Initial(distinct[0], mixed = false) else Initial("", mixed = true)
        }
        initial?.forEach { (field, init) -> values[field] = init.value }
        coverSupported = vm.fileExtensions(target.songs).any(::supportsCover)
    }

    // Portada actual: la que muestra la biblioteca para estas canciones.
    val paths = remember(target) { target.songs.mapTo(HashSet()) { it.path } }
    val currentArt = remember(state.grouped, state.artVersion) {
        state.grouped.values.firstNotNullOfOrNull { album ->
            album.firstOrNull { it.path in paths && it.albumArt != null }?.albumArt
        }
    }
    val preview = when (val c = cover) {
        CoverChange.Keep -> currentArt
        CoverChange.Remove -> null
        is CoverChange.Replace -> c.jpeg
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { vm.coverFromImage(uri)?.let { cover = CoverChange.Replace(it) } }
    }

    val changes = initial?.let { init ->
        fields.mapNotNull { field ->
            val now = values[field].orEmpty().trim()
            val before = init[field] ?: return@mapNotNull null
            val changed = if (before.mixed) now.isNotEmpty() else now != before.value.trim()
            if (changed) field to now else null
        }.toMap()
    }
    val canSave = changes != null && (changes.isNotEmpty() || cover != CoverChange.Keep)

    GlassBottomSheet(onDismiss = onDismiss, heightFraction = 1f) {
        Column(Modifier.weight(1f).imePadding()) {
            Text(
                if (target.isAlbum) "Editar álbum" else "Editar canción",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = EighthTheme.TextPrimary,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
            Text(
                if (target.isAlbum) "${target.name} · ${target.songs.size} canciones" else target.name,
                fontSize = 13.sp,
                color = EighthTheme.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
            )
            val init = initial
            if (init == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = EighthTheme.accent(animatedAura()), strokeWidth = 2.dp)
                }
            } else {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    CoverEditor(
                        art = preview,
                        supported = coverSupported,
                        changed = cover != CoverChange.Keep,
                        onClick = { coverMenu = true },
                    )
                    for (field in fields) {
                        val before = init.getValue(field)
                        TagTextField(
                            label = field.label(target.isAlbum),
                            value = values[field].orEmpty(),
                            onValueChange = { values[field] = it },
                            placeholder = if (before.mixed) "Varios valores (no se cambian)" else "",
                            numeric = field == TagField.TRACK || field == TagField.YEAR,
                        )
                    }
                    if (target.isAlbum) {
                        Text(
                            "Solo se escriben los campos que cambies.",
                            fontSize = 12.sp,
                            color = EighthTheme.TextTertiary,
                            modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 8.dp),
                        )
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 8.dp)
                    .navigationBarsPadding(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PillButton("Cancelar", onDismiss, Modifier.weight(1f))
                PillButton(
                    label = "Guardar",
                    onClick = {
                        val tagChanges = TagChanges(changes.orEmpty(), cover)
                        vm.editTags(target.songs.map { TagEditor.Edit(it, tagChanges) })
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    primary = true,
                    enabled = canSave,
                )
            }
        }
    }

    if (coverMenu) {
        ActionSheet(onDismiss = { coverMenu = false }) {
            ActionSheetHeader(title = "Portada", subtitle = target.name)
            ActionGroup {
                ActionRow(Icons.Rounded.PhotoLibrary, "Elegir foto", {
                    coverMenu = false
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                })
                ActionDivider()
                ActionRow(Icons.Rounded.Album, "Usar la de otro álbum", {
                    coverMenu = false
                    pickingAlbumCover = true
                })
            }
            if (preview != null) {
                ActionGroup {
                    ActionRow(Icons.Rounded.HideImage, "Quitar portada", {
                        coverMenu = false
                        cover = CoverChange.Remove
                    }, destructive = true)
                }
            }
        }
    }
    if (pickingAlbumCover) {
        CoverPickerSheet(
            grouped = state.grouped,
            keys = state.sortedAlbumKeys,
            onPick = { bytes ->
                cover = CoverChange.Replace(bytes)
                pickingAlbumCover = false
            },
            onDismiss = { pickingAlbumCover = false },
        )
    }
}

@Composable
private fun CoverEditor(art: ByteArray?, supported: Boolean, changed: Boolean, onClick: () -> Unit) {
    val bitmap = rememberArtBitmap(art, targetSize = 132.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(132.dp)
                .clip(RoundedCornerShape(EighthTheme.RadiusL))
                .background(Color.White.copy(alpha = 0.06f))
                .then(if (supported) Modifier.clickable(onClick = onClick) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(bitmap, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Rounded.Image, null, tint = EighthTheme.TextTertiary, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            if (supported) {
                PillButton("Cambiar portada", onClick, icon = Icons.Rounded.Image)
                if (changed) {
                    Text(
                        "Se guardará al pulsar Guardar.",
                        fontSize = 12.sp,
                        color = EighthTheme.TextTertiary,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                    )
                }
            } else {
                Text(
                    "Este formato no admite portada.",
                    fontSize = 13.sp,
                    color = EighthTheme.TextTertiary,
                )
            }
        }
    }
}

@Composable
private fun TagTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    numeric: Boolean,
) {
    val accent = EighthTheme.accent(animatedAura())
    Column(Modifier.padding(bottom = 10.dp)) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = EighthTheme.TextSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
        BasicTextField(
            value = value,
            onValueChange = { new -> onValueChange(if (numeric) new.filter { it.isDigit() }.take(4) else new) },
            singleLine = true,
            textStyle = TextStyle(color = EighthTheme.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(accent),
            keyboardOptions = KeyboardOptions(
                capitalization = if (numeric) KeyboardCapitalization.None else KeyboardCapitalization.Words,
                keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(EighthTheme.RadiusM))
                        .background(Color.White.copy(alpha = 0.07f))
                        .border(BorderStroke(0.7.dp, Color.White.copy(alpha = 0.08f)), RoundedCornerShape(EighthTheme.RadiusM))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, color = EighthTheme.TextTertiary, fontSize = 15.sp)
                    }
                    inner()
                }
            },
        )
    }
}

/** Portadas de la biblioteca para reutilizar una en otra canción o álbum. */
@Composable
private fun CoverPickerSheet(
    grouped: Map<String, List<Song>>,
    keys: List<String>,
    onPick: (ByteArray) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val albums = remember(grouped, keys) {
        keys.mapNotNull { key -> grouped[key]?.firstNotNullOfOrNull { it.albumArt }?.let { key to it } }
    }
    val shown = remember(albums, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) albums else albums.filter { it.first.lowercase().contains(q) }
    }
    GlassBottomSheet(onDismiss = onDismiss, heightFraction = 1f) {
        Text(
            "Usar la de otro álbum",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = EighthTheme.TextPrimary,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 10.dp),
        )
        TagTextField(
            label = "Buscar",
            value = query,
            onValueChange = { query = it },
            placeholder = "Nombre del álbum",
            numeric = false,
        )
        if (shown.isEmpty()) {
            Text(
                if (albums.isEmpty()) "Ningún álbum tiene portada todavía." else "Sin resultados.",
                fontSize = 14.sp,
                color = EighthTheme.TextTertiary,
                modifier = Modifier.padding(start = 4.dp, top = 12.dp),
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.weight(1f).imePadding(),
            contentPadding = PaddingValues(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shown, key = { it.first }) { (name, art) ->
                val bitmap = rememberArtBitmap(art, targetSize = 120.dp)
                Column(Modifier.clickable { onPick(art) }) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(EighthTheme.RadiusM))
                            .background(Color.White.copy(alpha = 0.06f)),
                    ) {
                        if (bitmap != null) {
                            Image(bitmap, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        name,
                        fontSize = 12.sp,
                        color = EighthTheme.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
