package com.dskilushang.bpmdskstudio

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class LibrarySnapshot(
    val library: List<LibraryTrack>,
    val playlists: List<PlaylistCollection>,
    val activePlaylistId: String
) {
    fun activePlaylist(): PlaylistCollection =
        playlists.firstOrNull { it.id == activePlaylistId }
            ?: playlists.firstOrNull()
            ?: PlaylistCollection(MusicLibraryStore.DEFAULT_PLAYLIST_ID, MusicLibraryStore.DEFAULT_PLAYLIST_NAME)

    fun tracksForPlaylist(playlistId: String): List<LibraryTrack> {
        val byUri = library.associateBy { it.uri }
        val playlist = playlists.firstOrNull { it.id == playlistId } ?: return emptyList()
        return playlist.trackUris.mapNotNull { byUri[it] }
    }
}

data class PlaylistImportReport(
    val snapshot: LibrarySnapshot,
    val playlistName: String,
    val totalTracks: Int,
    val directlyAvailable: Int,
    val autoRelinked: Int,
    val missingCount: Int
)

data class LibraryRefreshReport(
    val snapshot: LibrarySnapshot,
    val totalTracks: Int,
    val availableTracks: Int,
    val missingTracks: Int
)

class MusicLibraryStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadSnapshot(): LibrarySnapshot {
        migrateLegacyIfNeeded()
        val library = readLibrary()
        var playlists = readPlaylists()
        if (playlists.isEmpty()) {
            playlists = listOf(PlaylistCollection(DEFAULT_PLAYLIST_ID, DEFAULT_PLAYLIST_NAME, emptyList()))
            savePlaylists(playlists)
        }
        val storedActive = preferences.getString(KEY_ACTIVE_PLAYLIST, null)
        val activeId = playlists.firstOrNull { it.id == storedActive }?.id ?: playlists.first().id
        return LibrarySnapshot(library, playlists, activeId)
    }

    @Synchronized
    fun upsertLibraryTracks(newTracks: List<LibraryTrack>): LibrarySnapshot {
        val snapshot = loadSnapshot()
        val byUri = snapshot.library.associateBy { it.uri }.toMutableMap()
        newTracks.forEach { incoming ->
            val existing = byUri[incoming.uri]
            byUri[incoming.uri] = if (existing == null) {
                incoming
            } else {
                existing.copy(
                    title = incoming.title.ifBlank { existing.title },
                    artist = incoming.artist ?: existing.artist,
                    album = incoming.album ?: existing.album,
                    durationSeconds = incoming.durationSeconds ?: existing.durationSeconds,
                    bpm = incoming.bpm ?: existing.bpm,
                    format = incoming.format ?: existing.format,
                    fileName = incoming.fileName.ifBlank { existing.fileName },
                    available = incoming.available,
                    metadataLoaded = existing.metadataLoaded || incoming.metadataLoaded
                )
            }
        }
        val updatedLibrary = byUri.values.toList()
        saveLibrary(updatedLibrary)
        return snapshot.copy(library = updatedLibrary)
    }

    @Synchronized
    fun removeTrackFromLibrary(uri: String): LibrarySnapshot {
        val snapshot = loadSnapshot()
        val updatedLibrary = snapshot.library.filterNot { it.uri == uri }
        val updatedPlaylists = snapshot.playlists.map { pl ->
            pl.copy(trackUris = pl.trackUris.filterNot { it == uri })
        }
        saveLibrary(updatedLibrary)
        savePlaylists(updatedPlaylists)
        return snapshot.copy(library = updatedLibrary, playlists = updatedPlaylists)
    }

    @Synchronized
    fun setActivePlaylist(playlistId: String): LibrarySnapshot {
        val snapshot = loadSnapshot()
        val resolved = snapshot.playlists.firstOrNull { it.id == playlistId }?.id ?: snapshot.activePlaylistId
        preferences.edit().putString(KEY_ACTIVE_PLAYLIST, resolved).apply()
        return snapshot.copy(activePlaylistId = resolved)
    }

    @Synchronized
    fun createPlaylist(rawName: String): LibrarySnapshot {
        val snapshot = loadSnapshot()
        val cleanName = rawName.trim().takeIf { it.isNotEmpty() }
            ?: "Playlist ${snapshot.playlists.size + 1}"
        val newPlaylist = PlaylistCollection(
            id = "pl_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            trackUris = emptyList()
        )
        val updated = snapshot.playlists + newPlaylist
        savePlaylists(updated)
        preferences.edit().putString(KEY_ACTIVE_PLAYLIST, newPlaylist.id).apply()
        return snapshot.copy(playlists = updated, activePlaylistId = newPlaylist.id)
    }

    @Synchronized
    fun renamePlaylist(playlistId: String, rawName: String): LibrarySnapshot {
        val snapshot = loadSnapshot()
        val cleanName = rawName.trim()
        if (cleanName.isEmpty()) return snapshot
        val updated = snapshot.playlists.map { pl ->
            if (pl.id == playlistId) pl.copy(name = cleanName) else pl
        }
        savePlaylists(updated)
        return snapshot.copy(playlists = updated)
    }

    @Synchronized
    fun deletePlaylist(playlistId: String): LibrarySnapshot {
        val snapshot = loadSnapshot()
        if (snapshot.playlists.size <= 1) return snapshot
        val updated = snapshot.playlists.filterNot { it.id == playlistId }
        val nextActive = if (snapshot.activePlaylistId == playlistId) updated.first().id else snapshot.activePlaylistId
        savePlaylists(updated)
        preferences.edit().putString(KEY_ACTIVE_PLAYLIST, nextActive).apply()
        return snapshot.copy(playlists = updated, activePlaylistId = nextActive)
    }

    @Synchronized
    fun addTrackToPlaylist(playlistId: String, track: LibraryTrack): LibrarySnapshot {
        val afterLib = upsertLibraryTracks(listOf(track))
        val targetId = afterLib.playlists.firstOrNull { it.id == playlistId }?.id ?: afterLib.activePlaylistId
        val updatedPlaylists = afterLib.playlists.map { pl ->
            if (pl.id == targetId && pl.trackUris.none { it == track.uri }) {
                pl.copy(trackUris = pl.trackUris + track.uri)
            } else {
                pl
            }
        }
        savePlaylists(updatedPlaylists)
        return afterLib.copy(playlists = updatedPlaylists)
    }

    @Synchronized
    fun removeTrackFromPlaylist(playlistId: String, uri: String): LibrarySnapshot {
        val snapshot = loadSnapshot()
        val updatedPlaylists = snapshot.playlists.map { pl ->
            if (pl.id == playlistId) pl.copy(trackUris = pl.trackUris.filterNot { it == uri }) else pl
        }
        savePlaylists(updatedPlaylists)
        return snapshot.copy(playlists = updatedPlaylists)
    }

    @Synchronized
    fun moveTrackInPlaylist(playlistId: String, uri: String, direction: Int): LibrarySnapshot {
        val snapshot = loadSnapshot()
        val updatedPlaylists = snapshot.playlists.map { pl ->
            if (pl.id == playlistId) {
                val idx = pl.trackUris.indexOf(uri)
                pl.copy(trackUris = DjConsoleMath.moveItem(pl.trackUris, idx, direction))
            } else {
                pl
            }
        }
        savePlaylists(updatedPlaylists)
        return snapshot.copy(playlists = updatedPlaylists)
    }

    @Synchronized
    fun relinkTrack(oldUri: String, replacement: LibraryTrack): LibrarySnapshot {
        val snapshot = loadSnapshot()
        val updatedLibrary = buildList<LibraryTrack> {
            var replaced = false
            for (item in snapshot.library) {
                if (item.uri == oldUri) {
                    if (none { it.uri == replacement.uri }) {
                        add(replacement.copy(available = true))
                    }
                    replaced = true
                } else if (item.uri != replacement.uri) {
                    add(item)
                }
            }
            if (!replaced && none { it.uri == replacement.uri }) {
                add(replacement.copy(available = true))
            }
        }
        val updatedPlaylists = snapshot.playlists.map { pl ->
            val mapped = pl.trackUris.map { if (it == oldUri) replacement.uri else it }.distinct()
            pl.copy(trackUris = mapped)
        }
        saveLibrary(updatedLibrary)
        savePlaylists(updatedPlaylists)
        return snapshot.copy(library = updatedLibrary, playlists = updatedPlaylists)
    }

    @Synchronized
    fun exportPlaylistJson(playlistId: String): Pair<String, String> {
        val snapshot = loadSnapshot()
        val playlist = snapshot.playlists.firstOrNull { it.id == playlistId } ?: snapshot.activePlaylist()
        val tracks = snapshot.tracksForPlaylist(playlist.id)
        return playlist.name to PlaylistJsonCodec.encodePlaylist(playlist.name, tracks)
    }

    fun importPlaylistJson(context: Context, json: String): PlaylistImportReport {
        val payload = PlaylistJsonCodec.decodePlaylist(json)
        val current = loadSnapshot()
        val localAvailable = current.library.filter { it.available }

        val resolvedTracks = mutableListOf<LibraryTrack>()
        var directlyAvailable = 0
        var autoRelinked = 0
        var missingCount = 0

        for (imported in payload.tracks) {
            val accessible = AudioMetadataExtractor.isUriAccessible(context, imported.uri)
            if (accessible) {
                val extracted = AudioMetadataExtractor.extractTrack(context, Uri.parse(imported.uri))
                resolvedTracks.add(
                    extracted.copy(
                        artist = extracted.artist ?: imported.artist,
                        album = extracted.album ?: imported.album,
                        durationSeconds = extracted.durationSeconds ?: imported.durationSeconds,
                        bpm = extracted.bpm ?: imported.bpm,
                        format = extracted.format ?: imported.format,
                        available = true
                    )
                )
                directlyAvailable++
            } else {
                val candidate = LibraryQueryEngine.findRelinkCandidate(imported, localAvailable)
                if (candidate != null && AudioMetadataExtractor.isUriAccessible(context, candidate.uri)) {
                    resolvedTracks.add(candidate.copy(available = true))
                    autoRelinked++
                } else {
                    resolvedTracks.add(imported.copy(available = false))
                    missingCount++
                }
            }
        }

        val snapshotAfterImport = synchronized(this) {
            val afterUpsert = upsertLibraryTracks(resolvedTracks)
            val newId = "pl_${UUID.randomUUID().toString().take(8)}"
            val importedPlaylist = PlaylistCollection(
                id = newId,
                name = payload.name,
                trackUris = resolvedTracks.map { it.uri }.distinct()
            )
            val updatedPlaylists = afterUpsert.playlists + importedPlaylist
            savePlaylists(updatedPlaylists)
            preferences.edit().putString(KEY_ACTIVE_PLAYLIST, newId).apply()
            afterUpsert.copy(playlists = updatedPlaylists, activePlaylistId = newId)
        }

        return PlaylistImportReport(
            snapshot = snapshotAfterImport,
            playlistName = payload.name,
            totalTracks = resolvedTracks.size,
            directlyAvailable = directlyAvailable,
            autoRelinked = autoRelinked,
            missingCount = missingCount
        )
    }

    /**
     * Checks availability for all library tracks off the UI thread, and only extracts metadata
     * for newly accessible tracks whose metadata has not yet been loaded.
     */
    fun refreshLibrary(context: Context): LibraryRefreshReport {
        val snapshot = loadSnapshot()
        var availableCount = 0
        var missingCount = 0

        val refreshed = snapshot.library.map { track ->
            val accessible = AudioMetadataExtractor.isUriAccessible(context, track.uri)
            if (accessible) {
                availableCount++
                if (!track.metadataLoaded || track.durationSeconds == null) {
                    val fresh = AudioMetadataExtractor.extractTrack(context, Uri.parse(track.uri))
                    track.copy(
                        title = fresh.title.ifBlank { track.title },
                        artist = fresh.artist ?: track.artist,
                        album = fresh.album ?: track.album,
                        durationSeconds = fresh.durationSeconds ?: track.durationSeconds,
                        bpm = fresh.bpm ?: track.bpm,
                        format = fresh.format ?: track.format,
                        fileName = fresh.fileName.ifBlank { track.fileName },
                        available = true,
                        metadataLoaded = true
                    )
                } else {
                    track.copy(available = true)
                }
            } else {
                missingCount++
                track.copy(available = false)
            }
        }

        val updated = synchronized(this) {
            saveLibrary(refreshed)
            loadSnapshot()
        }
        return LibraryRefreshReport(
            snapshot = updated,
            totalTracks = refreshed.size,
            availableTracks = availableCount,
            missingTracks = missingCount
        )
    }

    private fun migrateLegacyIfNeeded() {
        if (preferences.contains(KEY_LIBRARY_V2) || preferences.contains(KEY_PLAYLISTS_V2)) return
        val legacyJson = preferences.getString(KEY_LEGACY_PLAYLIST, null) ?: return
        runCatching {
            val array = JSONArray(legacyJson)
            val tracks = mutableListOf<LibraryTrack>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val uri = obj.optString("uri")
                val title = obj.optString("title")
                if (uri.isNotBlank() && title.isNotBlank()) {
                    tracks.add(
                        LibraryTrack(
                            uri = uri,
                            title = title.substringBeforeLast('.').ifBlank { title },
                            format = AudioMetadataExtractor.inferFormatFromNameOrMime(title, null),
                            fileName = title,
                            available = true,
                            metadataLoaded = false
                        )
                    )
                }
            }
            saveLibrary(tracks)
            savePlaylists(
                listOf(
                    PlaylistCollection(
                        id = DEFAULT_PLAYLIST_ID,
                        name = DEFAULT_PLAYLIST_NAME,
                        trackUris = tracks.map { it.uri }
                    )
                )
            )
            preferences.edit().putString(KEY_ACTIVE_PLAYLIST, DEFAULT_PLAYLIST_ID).apply()
        }
    }

    private fun readLibrary(): List<LibraryTrack> {
        val json = preferences.getString(KEY_LIBRARY_V2, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(json)
            buildList<LibraryTrack> {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val uri = obj.optString("uri")
                    val title = obj.optString("title")
                    if (uri.isBlank() || title.isBlank()) continue
                    add(
                        LibraryTrack(
                            uri = uri,
                            title = title,
                            artist = obj.optString("artist").takeIf { it.isNotBlank() },
                            album = obj.optString("album").takeIf { it.isNotBlank() },
                            durationSeconds = if (obj.has("durationSeconds") && !obj.isNull("durationSeconds")) {
                                obj.optDouble("durationSeconds").takeIf { it.isFinite() && it > 0.0 }
                            } else null,
                            bpm = if (obj.has("bpm") && !obj.isNull("bpm")) {
                                obj.optDouble("bpm").takeIf { it.isFinite() && it > 0.0 }
                            } else null,
                            format = obj.optString("format").takeIf { it.isNotBlank() },
                            fileName = obj.optString("fileName"),
                            available = obj.optBoolean("available", true),
                            metadataLoaded = obj.optBoolean("metadataLoaded", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveLibrary(tracks: List<LibraryTrack>) {
        val array = JSONArray()
        tracks.forEach { t ->
            val obj = JSONObject()
                .put("uri", t.uri)
                .put("title", t.title)
                .put("artist", t.artist ?: JSONObject.NULL)
                .put("album", t.album ?: JSONObject.NULL)
                .put("durationSeconds", t.durationSeconds ?: JSONObject.NULL)
                .put("bpm", t.bpm ?: JSONObject.NULL)
                .put("format", t.format ?: JSONObject.NULL)
                .put("fileName", t.fileName)
                .put("available", t.available)
                .put("metadataLoaded", t.metadataLoaded)
            array.put(obj)
        }
        preferences.edit().putString(KEY_LIBRARY_V2, array.toString()).apply()
    }

    private fun readPlaylists(): List<PlaylistCollection> {
        val json = preferences.getString(KEY_PLAYLISTS_V2, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(json)
            buildList<PlaylistCollection> {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("name")
                    if (id.isBlank() || name.isBlank()) continue
                    val urisArray = obj.optJSONArray("trackUris") ?: JSONArray()
                    val uris = buildList<String> {
                        for (j in 0 until urisArray.length()) {
                            val u = urisArray.optString(j)
                            if (u.isNotBlank()) add(u)
                        }
                    }
                    add(PlaylistCollection(id = id, name = name, trackUris = uris))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun savePlaylists(playlists: List<PlaylistCollection>) {
        val array = JSONArray()
        playlists.forEach { pl ->
            val uris = JSONArray()
            pl.trackUris.forEach { uris.put(it) }
            array.put(
                JSONObject()
                    .put("id", pl.id)
                    .put("name", pl.name)
                    .put("trackUris", uris)
            )
        }
        preferences.edit().putString(KEY_PLAYLISTS_V2, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "bpm_dsk_music"
        private const val KEY_LEGACY_PLAYLIST = "playlist"
        private const val KEY_LIBRARY_V2 = "library_tracks_v2"
        private const val KEY_PLAYLISTS_V2 = "playlists_v2"
        private const val KEY_ACTIVE_PLAYLIST = "active_playlist_id"
        const val DEFAULT_PLAYLIST_ID = "default"
        const val DEFAULT_PLAYLIST_NAME = "Playlist principale"
    }
}
