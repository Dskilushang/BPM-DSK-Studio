package com.dskilushang.bpmdskstudio

import java.util.Locale

data class LibraryTrack(
    val uri: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val durationSeconds: Double? = null,
    val bpm: Double? = null,
    val format: String? = null,
    val fileName: String = "",
    val available: Boolean = true,
    val metadataLoaded: Boolean = false
) {
    fun displayArtist(): String = artist?.takeIf { it.isNotBlank() } ?: UNKNOWN_ARTIST
    fun displayAlbum(): String = album?.takeIf { it.isNotBlank() } ?: UNKNOWN_ALBUM
    fun displayFormat(): String = format?.takeIf { it.isNotBlank() } ?: UNKNOWN_FORMAT

    companion object {
        const val UNKNOWN_ARTIST = "Artiste inconnu"
        const val UNKNOWN_ALBUM = "Album inconnu"
        const val UNKNOWN_FORMAT = "Inconnu"
    }
}

data class PlaylistCollection(
    val id: String,
    val name: String,
    val trackUris: List<String> = emptyList()
)

data class ExportedPlaylistPayload(
    val name: String,
    val tracks: List<LibraryTrack>
)

enum class LibrarySortField(val label: String) {
    TITLE("TITRE"),
    ARTIST("ARTISTE"),
    ALBUM("ALBUM"),
    DURATION("DURÉE"),
    BPM("BPM");

    fun next(): LibrarySortField {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }
}

internal object LibraryQueryEngine {
    fun filterTracks(tracks: List<LibraryTrack>, query: String): List<LibraryTrack> {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return tracks
        return tracks.filter { track ->
            track.title.lowercase(Locale.ROOT).contains(needle) ||
                (track.artist?.lowercase(Locale.ROOT)?.contains(needle) == true) ||
                (track.album?.lowercase(Locale.ROOT)?.contains(needle) == true) ||
                track.fileName.lowercase(Locale.ROOT).contains(needle)
        }
    }

    fun sortTracks(
        tracks: List<LibraryTrack>,
        field: LibrarySortField,
        ascending: Boolean = true
    ): List<LibraryTrack> {
        val sign = if (ascending) 1 else -1
        return tracks.sortedWith { a, b ->
            val cmp = when (field) {
                LibrarySortField.TITLE ->
                    a.title.lowercase(Locale.ROOT).compareTo(b.title.lowercase(Locale.ROOT)) * sign
                LibrarySortField.ARTIST -> compareNullableString(a.artist, b.artist, sign)
                LibrarySortField.ALBUM -> compareNullableString(a.album, b.album, sign)
                LibrarySortField.DURATION -> compareNullableDouble(a.durationSeconds, b.durationSeconds, sign)
                LibrarySortField.BPM -> compareNullableDouble(a.bpm, b.bpm, sign)
            }
            if (cmp != 0) cmp
            else a.title.lowercase(Locale.ROOT).compareTo(b.title.lowercase(Locale.ROOT))
        }
    }

    fun filterAndSort(
        tracks: List<LibraryTrack>,
        query: String,
        field: LibrarySortField,
        ascending: Boolean = true
    ): List<LibraryTrack> = sortTracks(filterTracks(tracks, query), field, ascending)

    /**
     * Attempts to reassociate an unavailable imported/moved track against already-available local tracks
     * by matching normalized fileName first, then normalized title + artist.
     */
    fun findRelinkCandidate(
        missingTrack: LibraryTrack,
        availableLocalTracks: List<LibraryTrack>
    ): LibraryTrack? {
        val available = availableLocalTracks.filter { it.available }
        if (available.isEmpty()) return null

        val targetFile = missingTrack.fileName.trim().lowercase(Locale.ROOT)
        if (targetFile.isNotEmpty()) {
            available.firstOrNull { it.fileName.trim().lowercase(Locale.ROOT) == targetFile }?.let { return it }
        }

        val targetTitle = missingTrack.title.trim().lowercase(Locale.ROOT)
        val targetArtist = missingTrack.artist?.trim()?.lowercase(Locale.ROOT)
        if (targetTitle.isNotEmpty() && !targetArtist.isNullOrEmpty()) {
            available.firstOrNull {
                it.title.trim().lowercase(Locale.ROOT) == targetTitle &&
                    it.artist?.trim()?.lowercase(Locale.ROOT) == targetArtist
            }?.let { return it }
        }

        if (targetTitle.isNotEmpty()) {
            val titleMatches = available.filter { it.title.trim().lowercase(Locale.ROOT) == targetTitle }
            if (titleMatches.size == 1) return titleMatches.first()
        }

        return null
    }

    private fun compareNullableString(a: String?, b: String?, sign: Int): Int {
        val aVal = a?.trim()?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT)
        val bVal = b?.trim()?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT)
        return when {
            aVal == null && bVal == null -> 0
            aVal == null -> 1 // Unknown values always stay at the bottom
            bVal == null -> -1
            else -> aVal.compareTo(bVal) * sign
        }
    }

    private fun compareNullableDouble(a: Double?, b: Double?, sign: Int): Int {
        val aValid = a?.takeIf { it.isFinite() && it > 0.0 }
        val bValid = b?.takeIf { it.isFinite() && it > 0.0 }
        return when {
            aValid == null && bValid == null -> 0
            aValid == null -> 1 // Unknown values always stay at the bottom
            bValid == null -> -1
            else -> aValid.compareTo(bValid) * sign
        }
    }
}

/**
 * Pure Kotlin lightweight JSON codec for playlist export/import and local persistence.
 * Avoids Android org.json stub limitations in JVM unit tests.
 */
internal object PlaylistJsonCodec {
    private const val FORMAT_ID = "bpm-dsk-playlist"
    private const val FORMAT_VERSION = 1

    fun encodePlaylist(name: String, tracks: List<LibraryTrack>): String {
        val sb = StringBuilder(256 + tracks.size * 160)
        sb.append("{\n")
        sb.append("  \"format\": ").append(quote(FORMAT_ID)).append(",\n")
        sb.append("  \"version\": ").append(FORMAT_VERSION).append(",\n")
        sb.append("  \"name\": ").append(quote(name)).append(",\n")
        sb.append("  \"note\": ").append(quote("Les URI Android locales peuvent necessiter une reassociation sur un autre appareil.")).append(",\n")
        sb.append("  \"tracks\": [")
        if (tracks.isNotEmpty()) sb.append('\n')
        tracks.forEachIndexed { index, track ->
            sb.append("    {\n")
            sb.append("      \"uri\": ").append(quote(track.uri)).append(",\n")
            sb.append("      \"title\": ").append(quote(track.title)).append(",\n")
            sb.append("      \"artist\": ").append(nullableQuote(track.artist)).append(",\n")
            sb.append("      \"album\": ").append(nullableQuote(track.album)).append(",\n")
            sb.append("      \"durationSeconds\": ").append(nullableDouble(track.durationSeconds)).append(",\n")
            sb.append("      \"bpm\": ").append(nullableDouble(track.bpm)).append(",\n")
            sb.append("      \"format\": ").append(nullableQuote(track.format)).append(",\n")
            sb.append("      \"fileName\": ").append(quote(track.fileName)).append('\n')
            sb.append("    }")
            if (index < tracks.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append(if (tracks.isNotEmpty()) "  ]\n" else "]\n")
        sb.append("}\n")
        return sb.toString()
    }

    fun decodePlaylist(json: String): ExportedPlaylistPayload {
        val root = MiniJsonParser(json).parseValue() as? Map<*, *>
            ?: throw IllegalArgumentException("Format JSON de playlist invalide.")
        val name = (root["name"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: "Playlist importée"
        val rawTracks = root["tracks"] as? List<*>
            ?: throw IllegalArgumentException("Champ 'tracks' manquant dans la playlist JSON.")

        val tracks = buildList<LibraryTrack> {
            for (item in rawTracks) {
                val obj = item as? Map<*, *> ?: continue
                val uri = (obj["uri"] as? String)?.trim().orEmpty()
                val title = (obj["title"] as? String)?.trim().orEmpty()
                if (uri.isEmpty() && title.isEmpty()) continue
                val artist = (obj["artist"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                val album = (obj["album"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                val duration = (obj["durationSeconds"] as? Number)?.toDouble()?.takeIf { it.isFinite() && it > 0.0 }
                val bpm = (obj["bpm"] as? Number)?.toDouble()?.takeIf { it.isFinite() && it > 0.0 }
                val format = (obj["format"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                val fileName = (obj["fileName"] as? String)?.trim().orEmpty()
                add(
                    LibraryTrack(
                        uri = uri.ifEmpty { "missing://$title" },
                        title = title.ifEmpty { fileName.ifEmpty { "Titre inconnu" } },
                        artist = artist,
                        album = album,
                        durationSeconds = duration,
                        bpm = bpm,
                        format = format,
                        fileName = fileName,
                        available = false, // Must always be verified against Android SAF upon import!
                        metadataLoaded = duration != null || artist != null || album != null
                    )
                )
            }
        }
        return ExportedPlaylistPayload(name = name, tracks = tracks)
    }

    internal fun quote(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u%04x".format(ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun nullableQuote(value: String?): String =
        if (value.isNullOrBlank()) "null" else quote(value)

    private fun nullableDouble(value: Double?): String =
        if (value == null || !value.isFinite() || value <= 0.0) "null" else String.format(Locale.US, "%.3f", value)
}

internal class MiniJsonParser(private val input: String) {
    private var pos = 0

    fun parseValue(): Any? {
        skipWhitespace()
        if (pos >= input.length) throw IllegalArgumentException("JSON vide ou incomplet.")
        return when (val ch = input[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> throw IllegalArgumentException("Caractère JSON inattendu '$ch' à la position $pos.")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        pos++ // '{'
        skipWhitespace()
        val result = LinkedHashMap<String, Any?>()
        if (peek() == '}') {
            pos++
            return result
        }
        while (true) {
            skipWhitespace()
            if (peek() != '"') throw IllegalArgumentException("Clé JSON attendue à la position $pos.")
            val key = parseString()
            skipWhitespace()
            if (peek() != ':') throw IllegalArgumentException("':' attendu après la clé '$key'.")
            pos++
            result[key] = parseValue()
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return result
                }
                else -> throw IllegalArgumentException("',' ou '}' attendu à la position $pos.")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        pos++ // '['
        skipWhitespace()
        val result = ArrayList<Any?>()
        if (peek() == ']') {
            pos++
            return result
        }
        while (true) {
            result.add(parseValue())
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return result
                }
                else -> throw IllegalArgumentException("',' ou ']' attendu à la position $pos.")
            }
        }
    }

    private fun parseString(): String {
        pos++ // '"'
        val sb = StringBuilder()
        while (pos < input.length) {
            val ch = input[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= input.length) throw IllegalArgumentException("Chaîne JSON tronquée.")
                    when (val esc = input[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > input.length) throw IllegalArgumentException("Séquence \\u invalide.")
                            val hex = input.substring(pos, pos + 4)
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Échappement JSON invalide '\\$esc'.")
                    }
                }
                else -> sb.append(ch)
            }
        }
        throw IllegalArgumentException("Chaîne JSON non fermée.")
    }

    private fun parseNumber(): Double {
        val start = pos
        if (peek() == '-') pos++
        while (pos < input.length && input[pos] in '0'..'9') pos++
        if (peek() == '.') {
            pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        if (peek() == 'e' || peek() == 'E') {
            pos++
            if (peek() == '+' || peek() == '-') pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        return input.substring(start, pos).toDoubleOrNull()
            ?: throw IllegalArgumentException("Nombre JSON invalide à la position $start.")
    }

    private fun parseLiteral(literal: String, value: Any?): Any? {
        if (!input.startsWith(literal, pos)) {
            throw IllegalArgumentException("Littéral '$literal' attendu à la position $pos.")
        }
        pos += literal.length
        return value
    }

    private fun skipWhitespace() {
        while (pos < input.length && input[pos].isWhitespace()) pos++
    }

    private fun peek(): Char? = if (pos < input.length) input[pos] else null
}
