package com.xly.u_8th.download

import java.net.URI

/** Validación de enlaces: de momento solo YouTube y YouTube Music. */
object YoutubeUrls {

    private val URL_IN_TEXT = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    private val HOSTS = setOf(
        "youtube.com", "www.youtube.com", "m.youtube.com",
        "music.youtube.com", "youtu.be", "www.youtu.be",
    )

    /**
     * Primer enlace de YouTube dentro de [text] (al compartir desde la app
     * de YouTube llega "Título https://youtu.be/…"), o null si no hay.
     */
    fun extract(text: String?): String? {
        if (text.isNullOrBlank()) return null
        return URL_IN_TEXT.findAll(text)
            .map { it.value.trimEnd('.', ',', ')', ']', '"', '\'') }
            .firstOrNull(::isYoutube)
    }

    fun isYoutube(url: String): Boolean {
        val host = runCatching { URI(url.trim()).host?.lowercase() }.getOrNull() ?: return false
        return host in HOSTS
    }

    /**
     * Un enlace a una canción (`watch?v=…`, `youtu.be/…`) baja solo esa
     * canción aunque arrastre un `list=` (en YouTube Music suele ser una
     * radio casi infinita). Listas y álbumes (`playlist?list=…`) se bajan
     * enteros.
     */
    fun isSingleTrack(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (host.endsWith("youtu.be")) return true
        val query = uri.rawQuery.orEmpty()
        return uri.path.orEmpty().startsWith("/watch") && query.split('&').any { it.startsWith("v=") } ||
            uri.path.orEmpty().startsWith("/shorts/")
    }

    /** Las listas de álbum de YouTube Music empiezan por "OLAK5uy_". */
    fun isMusicAlbum(url: String): Boolean = url.contains("list=OLAK5uy_")
}
