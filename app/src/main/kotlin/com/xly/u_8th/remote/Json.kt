package com.xly.u_8th.remote

/**
 * Escritor JSON mínimo (sin org.json, que no existe en los tests JVM).
 * Uso: `Json.obj { put("a", 1); arr("b") { value("x") } }`.
 */
class Json private constructor(private val sb: StringBuilder) {

    private var first = true

    private fun sep() {
        if (!first) sb.append(',')
        first = false
    }

    private fun key(k: String) {
        sep()
        quote(sb, k)
        sb.append(':')
    }

    fun put(k: String, v: String?) {
        key(k)
        if (v == null) sb.append("null") else quote(sb, v)
    }

    fun put(k: String, v: Number?) {
        key(k)
        sb.append(v?.toString() ?: "null")
    }

    fun put(k: String, v: Boolean) {
        key(k)
        sb.append(v)
    }

    fun obj(k: String, block: Json.() -> Unit) {
        key(k)
        nested('{', '}', block)
    }

    fun arr(k: String, block: Json.() -> Unit) {
        key(k)
        nested('[', ']', block)
    }

    /** Elemento de un array. */
    fun value(v: String?) {
        sep()
        if (v == null) sb.append("null") else quote(sb, v)
    }

    fun value(v: Number) {
        sep()
        sb.append(v)
    }

    fun obj(block: Json.() -> Unit) {
        sep()
        nested('{', '}', block)
    }

    fun arr(block: Json.() -> Unit) {
        sep()
        nested('[', ']', block)
    }

    private fun nested(open: Char, close: Char, block: Json.() -> Unit) {
        sb.append(open)
        Json(sb).block()
        sb.append(close)
    }

    companion object {
        fun obj(block: Json.() -> Unit): String {
            val sb = StringBuilder(256)
            sb.append('{')
            Json(sb).block()
            sb.append('}')
            return sb.toString()
        }

        fun quote(sb: StringBuilder, s: String) {
            sb.append('"')
            for (c in s) {
                when {
                    c == '"' -> sb.append("\\\"")
                    c == '\\' -> sb.append("\\\\")
                    c == '\n' -> sb.append("\\n")
                    c == '\r' -> sb.append("\\r")
                    c == '\t' -> sb.append("\\t")
                    // U+2028/2029 rompen JS antiguo; los de control, JSON.
                    c < ' ' || c == ' ' || c == ' ' ->
                        sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                    else -> sb.append(c)
                }
            }
            sb.append('"')
        }

        /** Extrae un campo string de un objeto JSON plano (cuerpos de la web). */
        fun stringField(json: String, field: String): String? {
            val m = Regex("\"" + Regex.escape(field) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json) ?: return null
            return unescape(m.groupValues[1])
        }

        private fun unescape(raw: String): String {
            if ('\\' !in raw) return raw
            val sb = StringBuilder(raw.length)
            var i = 0
            while (i < raw.length) {
                val c = raw[i++]
                if (c != '\\' || i >= raw.length) { sb.append(c); continue }
                when (val e = raw[i++]) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    'r' -> sb.append('\r')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'u' -> {
                        val code = raw.substring(i, minOf(i + 4, raw.length)).toIntOrNull(16)
                        if (code != null && i + 4 <= raw.length) { sb.append(code.toChar()); i += 4 } else sb.append("\\u")
                    }
                    else -> sb.append(e) // \" \\ \/
                }
            }
            return sb.toString()
        }

        /** Campo numérico entero de un objeto JSON plano. */
        fun longField(json: String, field: String): Long? =
            Regex("\"" + Regex.escape(field) + "\"\\s*:\\s*(-?\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()

        fun boolField(json: String, field: String): Boolean? =
            Regex("\"" + Regex.escape(field) + "\"\\s*:\\s*(true|false)").find(json)?.groupValues?.get(1)?.toBoolean()

        /** Array de strings sin escapes (ids). */
        fun idArrayField(json: String, field: String): List<String> {
            val body = Regex("\"" + Regex.escape(field) + "\"\\s*:\\s*\\[([^\\]]*)]").find(json)?.groupValues?.get(1) ?: return emptyList()
            return Regex("\"([^\"\\\\]*)\"").findAll(body).map { it.groupValues[1] }.toList()
        }
    }
}
