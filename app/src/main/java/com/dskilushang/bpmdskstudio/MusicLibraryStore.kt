package com.dskilushang.bpmdskstudio

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

data class PlaylistTrack(val uri: String, val title: String)

class MusicLibraryStore(context: Context) {
    private val preferences = context.getSharedPreferences("bpm_dsk_music", Context.MODE_PRIVATE)

    fun getPlaylist(): List<PlaylistTrack> {
        val json = preferences.getString("playlist", "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(json)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val uri = item.optString("uri")
                    val title = item.optString("title")
                    if (uri.isNotBlank() && title.isNotBlank()) add(PlaylistTrack(uri, title))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addToPlaylist(uri: Uri, title: String): List<PlaylistTrack> {
        val current = getPlaylist().toMutableList()
        if (current.none { it.uri == uri.toString() }) {
            current.add(PlaylistTrack(uri.toString(), title))
            savePlaylist(current)
        }
        return current
    }

    fun removeFromPlaylist(uri: String): List<PlaylistTrack> {
        val updated = getPlaylist().filterNot { it.uri == uri }
        savePlaylist(updated)
        return updated
    }

    fun moveTrack(uri: String, direction: Int): List<PlaylistTrack> {
        val tracks = getPlaylist().toMutableList()
        val currentIndex = tracks.indexOfFirst { it.uri == uri }
        if (currentIndex < 0) return tracks
        val targetIndex = (currentIndex + direction.coerceIn(-1, 1))
            .coerceIn(0, tracks.lastIndex)
        if (targetIndex != currentIndex) {
            val track = tracks.removeAt(currentIndex)
            tracks.add(targetIndex, track)
            savePlaylist(tracks)
        }
        return tracks
    }

    private fun savePlaylist(tracks: List<PlaylistTrack>) {
        val array = JSONArray()
        tracks.forEach { track ->
            array.put(JSONObject().put("uri", track.uri).put("title", track.title))
        }
        preferences.edit().putString("playlist", array.toString()).apply()
    }
}
