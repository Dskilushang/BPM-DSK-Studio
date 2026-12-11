package com.dskilushang.bpmdskstudio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.dskilushang.bpmdskstudio.diagnostics.DiagnosticJournal
import java.io.InputStream
import java.util.Locale

internal object AudioMetadataExtractor {

    fun isUriAccessible(context: Context, uriString: String): Boolean {
        if (uriString.isBlank() || uriString.startsWith("missing://")) return false
        return runCatching {
            val uri = Uri.parse(uriString)
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && idx >= 0) cursor.getString(idx) else null
        }
    }.getOrNull()

    /**
     * Reads real Android audio metadata off the UI thread.
     * Never invents missing artist, album, duration, format or BPM values.
     */
    fun extractTrack(context: Context, uri: Uri): LibraryTrack {
        val fileName = queryDisplayName(context, uri).orEmpty()
        val fallbackTitle = fileName
            .substringBeforeLast('.')
            .takeIf { it.isNotBlank() }
            ?: fileName.ifBlank { "Titre sans nom" }

        val accessible = isUriAccessible(context, uri.toString())
        if (!accessible) {
            return LibraryTrack(
                uri = uri.toString(),
                title = fallbackTitle,
                fileName = fileName,
                format = inferFormatFromNameOrMime(fileName, null),
                available = false,
                metadataLoaded = false
            )
        }

        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var durationSeconds: Double? = null
        var mimeType: String? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.takeIf { it.isNotEmpty() }
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()?.takeIf { it.isNotEmpty() }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim()?.takeIf { it.isNotEmpty() }
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()?.takeIf { it.isNotEmpty() }
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            if (durationMs != null && durationMs > 0L) {
                durationSeconds = durationMs / 1000.0
            }
            mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
        } catch (err: Exception) {
            DiagnosticJournal.write("WARN", "Extraction métadonnées partielle (${fileName.ifBlank { uri.toString() }}) : ${err.message}")
        } finally {
            runCatching { retriever.release() }
        }

        val resolvedMime = mimeType ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val format = inferFormatFromNameOrMime(fileName, resolvedMime)
        val bpm = readOptionalId3BpmTag(context, uri)

        return LibraryTrack(
            uri = uri.toString(),
            title = title ?: fallbackTitle,
            artist = artist,
            album = album,
            durationSeconds = durationSeconds,
            bpm = bpm,
            format = format,
            fileName = fileName,
            available = true,
            metadataLoaded = true
        )
    }

    internal fun inferFormatFromNameOrMime(fileName: String, mimeType: String?): String? {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        when (ext) {
            "mp3" -> return "MP3"
            "wav", "wave" -> return "WAV"
            "flac" -> return "FLAC"
            "ogg", "oga" -> return "OGG"
            "opus" -> return "OPUS"
            "aiff", "aif" -> return "AIFF"
            "m4a", "mp4", "aac" -> return "AAC/M4A"
        }
        val mime = mimeType?.lowercase(Locale.ROOT) ?: return null
        return when {
            mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
            mime.contains("wav") -> "WAV"
            mime.contains("flac") -> "FLAC"
            mime.contains("ogg") -> "OGG"
            mime.contains("opus") -> "OPUS"
            mime.contains("aiff") -> "AIFF"
            mime.contains("aac") || mime.contains("mp4") -> "AAC/M4A"
            else -> null
        }
    }

    /**
     * Lightweight read of an ID3v2 TBPM frame (if present in the header) without decoding audio.
     * Returns null when no real BPM tag exists — never fabricates a value.
     */
    private fun readOptionalId3BpmTag(context: Context, uri: Uri): Double? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            parseId3v2BpmFromStream(stream)
        }
    }.getOrNull()

    internal fun parseId3v2BpmFromStream(stream: InputStream): Double? {
        val header = ByteArray(10)
        if (readFully(stream, header, 10) < 10) return null
        if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
            return null
        }
        val majorVersion = header[3].toInt() and 0xFF
        if (majorVersion !in 3..4) return null

        val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
            ((header[7].toInt() and 0x7F) shl 14) or
            ((header[8].toInt() and 0x7F) shl 7) or
            (header[9].toInt() and 0x7F)
        val maxRead = tagSize.coerceIn(0, 65536)
        if (maxRead < 11) return null

        val tagBytes = ByteArray(maxRead)
        val actualRead = readFully(stream, tagBytes, maxRead)
        var offset = 0
        while (offset + 10 <= actualRead) {
            val f0 = tagBytes[offset].toInt() and 0xFF
            if (f0 == 0) break
            val frameId = String(tagBytes, offset, 4, Charsets.ISO_8859_1)
            val frameSize = if (majorVersion == 4) {
                ((tagBytes[offset + 4].toInt() and 0x7F) shl 21) or
                    ((tagBytes[offset + 5].toInt() and 0x7F) shl 14) or
                    ((tagBytes[offset + 6].toInt() and 0x7F) shl 7) or
                    (tagBytes[offset + 7].toInt() and 0x7F)
            } else {
                ((tagBytes[offset + 4].toInt() and 0xFF) shl 24) or
                    ((tagBytes[offset + 5].toInt() and 0xFF) shl 16) or
                    ((tagBytes[offset + 6].toInt() and 0xFF) shl 8) or
                    (tagBytes[offset + 7].toInt() and 0xFF)
            }
            offset += 10
            if (frameSize <= 0 || offset + frameSize > actualRead) break
            if (frameId == "TBPM") {
                val encoding = tagBytes[offset].toInt() and 0xFF
                val textBytes = tagBytes.copyOfRange(offset + 1, offset + frameSize)
                val raw = when (encoding) {
                    1 -> String(textBytes, Charsets.UTF_16)
                    2 -> String(textBytes, Charsets.UTF_16BE)
                    3 -> String(textBytes, Charsets.UTF_8)
                    else -> String(textBytes, Charsets.ISO_8859_1)
                }.trim { it <= ' ' || it == '\u0000' }
                val parsed = raw.replace(',', '.').toDoubleOrNull()
                if (parsed != null && parsed in 30.0..300.0) {
                    return parsed
                }
                return null
            }
            offset += frameSize
        }
        return null
    }

    private fun readFully(stream: InputStream, buffer: ByteArray, length: Int): Int {
        var total = 0
        while (total < length) {
            val read = stream.read(buffer, total, length - total)
            if (read <= 0) break
            total += read
        }
        return total
    }
}
