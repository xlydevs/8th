package com.xly.u_8th.download

import com.xly.u_8th.util.normSearch

/**
 * Claves para saber si un resultado de YouTube Music ya está en la
 * biblioteca: título sin coletillas ("(Radio Edit)", "- Remastered 2011")
 * y primer artista ("A, B & C feat. D" -> "a"), todo normalizado.
 */
object LibraryMatch {

    private val BRACKETS = Regex("""\s*[(\[][^)\]]*[)\]]""")
    private val DASH_SUFFIX = Regex("""\s+[-–—]\s+.*$""")
    private val ARTIST_SPLIT = Regex("""\s*(,|&|\bfeat\.?|\bft\.?|\bx\b|\by\b|\band\b)\s*""", RegexOption.IGNORE_CASE)

    fun title(s: String): String = normSearch(s.replace(BRACKETS, "").replace(DASH_SUFFIX, "")).ifEmpty { normSearch(s) }

    fun artist(s: String?): String = s?.let { normSearch(it.split(ARTIST_SPLIT).first()) }.orEmpty()

    fun key(title: String, artist: String?): String = title(title) + "|" + artist(artist)
}
