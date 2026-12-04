package com.xly.u_8th.download

import com.xly.u_8th.data.LyricsHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Qué se busca: canciones sueltas o álbumes enteros. */
enum class SearchKind(internal val params: String) {
    SONGS("EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"),
    ALBUMS("EgWKAQIYAWoKEAkQBRAKEAMQBA%3D%3D"),
}

/**
 * Un resultado de YouTube Music. [url] es lo que se encola en [Downloads]:
 * `watch?v=` para una canción, `playlist?list=OLAK5uy_…` para un álbum.
 * [detail] es la duración (canción) o el año (álbum).
 */
data class MusicResult(
    val id: String,
    val kind: SearchKind,
    val title: String,
    val artist: String?,
    val album: String?,
    val detail: String?,
    val thumbnail: String?,
) {
    val url: String
        get() = when (kind) {
            SearchKind.SONGS -> "https://music.youtube.com/watch?v=$id"
            SearchKind.ALBUMS -> "https://music.youtube.com/playlist?list=$id"
        }
}

/**
 * Buscador de YouTube Music. Usa la API interna de la web (InnerTube,
 * cliente WEB_REMIX): no es pública y puede cambiar, pero responde en
 * medio segundo, frente a los varios segundos de arrancar yt-dlp. Solo se
 * manda el texto buscado: ninguna cuenta ni dato del usuario.
 */
object MusicSearch {

    private const val ENDPOINT = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val CLIENT_VERSION = "1.20241127.01.00"
    private val JSON = "application/json".toMediaType()

    /** Busca [query]; lanza IOException si no hay red o la respuesta no se entiende. */
    suspend fun search(query: String, kind: SearchKind): List<MusicResult> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB_REMIX")
                        .put("clientVersion", CLIENT_VERSION)
                        .put("hl", "es"),
                ),
            )
            .put("query", query)
            .put("params", kind.params)
            .toString()
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .post(body.toRequestBody(JSON))
            .build()
        LyricsHttp.DefaultClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val text = response.body?.string() ?: throw IOException("Respuesta vacía")
            parse(JSONObject(text), kind)
        }
    }

    /** Saca los resultados de la respuesta de búsqueda (público para los tests). */
    fun parse(root: JSONObject, kind: SearchKind): List<MusicResult> {
        val sections = root.optJSONObject("contents")
            ?.optJSONObject("tabbedSearchResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")?.optJSONArray("contents")
            ?: return emptyList()
        val out = mutableListOf<MusicResult>()
        for (section in sections.objects()) {
            val shelf = section.optJSONObject("musicShelfRenderer") ?: continue
            for (entry in shelf.optJSONArray("contents").objects()) {
                val item = entry.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                parseItem(item, kind)?.let(out::add)
            }
        }
        return out.distinctBy { it.id }
    }

    private fun parseItem(item: JSONObject, kind: SearchKind): MusicResult? {
        val columns = item.optJSONArray("flexColumns").objects().map { col ->
            col.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")?.optJSONArray("runs")
                .objects().joinToString("") { it.optString("text") }
        }
        val title = columns.getOrNull(0)?.trim().orEmpty()
        if (title.isEmpty()) return null
        val parts = columns.getOrNull(1).orEmpty().split(" • ").map { it.trim() }.filter { it.isNotEmpty() }
        val thumb = item.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?.let { it.optJSONObject(it.length() - 1)?.optString("url") }
            ?.takeIf { it.isNotEmpty() }
            ?.let(::resizeThumb)
        return when (kind) {
            SearchKind.SONGS -> {
                val id = item.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotEmpty() }
                    ?: playEndpoint(item)?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotEmpty() }
                    ?: return null
                // "Artista • Álbum • 4:36" (el álbum puede faltar).
                val duration = parts.lastOrNull()?.takeIf { DURATION.matches(it) }
                val rest = if (duration != null) parts.dropLast(1) else parts
                MusicResult(id, kind, title, rest.getOrNull(0), rest.getOrNull(1), duration, thumb)
            }
            SearchKind.ALBUMS -> {
                val id = playEndpoint(item)?.optJSONObject("watchPlaylistEndpoint")?.optString("playlistId")
                    ?.takeIf { it.isNotEmpty() } ?: return null
                // "Álbum • Artista • 2001" (o "EP", "Sencillo"…).
                val year = parts.lastOrNull()?.takeIf { YEAR.matches(it) }
                val rest = (if (year != null) parts.dropLast(1) else parts).drop(1)
                MusicResult(id, kind, title, rest.joinToString(", ").ifEmpty { null }, parts.firstOrNull(), year, thumb)
            }
        }
    }

    private fun playEndpoint(item: JSONObject): JSONObject? =
        item.optJSONObject("overlay")?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")

    /** Las miniaturas llegan a 60-120 px; se piden a 226 (≈ 48 dp en pantallas densas). */
    internal fun resizeThumb(url: String): String = url.replace(SIZE_SUFFIX, "=w226-h226")

    private val DURATION = Regex("""\d{1,2}(:\d{2}){1,2}""")
    private val YEAR = Regex("""\d{4}""")
    private val SIZE_SUFFIX = Regex("""=w\d+-h\d+""")

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}
