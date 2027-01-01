package app.wave.android.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Playlists kept on this phone, so they work without a Wave account: make one, add any song (from Spotify, Wave,
 * Audius or this device), reorder by adding, remove, rename, delete. A Spotify song is played through Spotify; the
 * rest through Wave's own player.
 */
@Serializable
data class LocalEntry(val track: Track? = null, val sp: SpTrack? = null, val addedAt: Long = System.currentTimeMillis()) {
    val title get() = sp?.name ?: track?.title.orEmpty()
    val artist get() = sp?.artists?.joinToString(", ") { it.name } ?: track?.artist_name.orEmpty()
    val art get() = sp?.album?.images?.firstOrNull()?.url ?: track?.artwork_url
    val key get() = sp?.uri ?: track?.let { it.local_uri ?: it.direct_url ?: it.id }.orEmpty()
    val isSpotify get() = sp != null
    val durationMs get() = sp?.duration_ms ?: ((track?.duration_sec ?: 0) * 1000L)
}

@Serializable
data class LocalPlaylist(val id: String, val name: String, val created: Long = System.currentTimeMillis(), val entries: List<LocalEntry> = emptyList()) {
    val art get() = entries.firstNotNullOfOrNull { it.art }
}

object LocalPlaylists {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val ser = ListSerializer(LocalPlaylist.serializer())
    private val _all = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    val all: StateFlow<List<LocalPlaylist>> = _all
    private var file: File? = null

    fun init(ctx: Context) {
        if (file != null) return
        val f = File(ctx.filesDir, "playlists.json"); file = f
        _all.value = runCatching { json.decodeFromString(ser, f.readText()) }.getOrDefault(emptyList())
    }

    private fun save(list: List<LocalPlaylist>) {
        _all.value = list
        runCatching { file?.let { f -> val tmp = File(f.parentFile, f.name + ".tmp"); tmp.writeText(json.encodeToString(ser, list)); tmp.renameTo(f) } }
    }

    fun get(id: String) = _all.value.firstOrNull { it.id == id }

    fun create(name: String, first: LocalEntry? = null): LocalPlaylist {
        val p = LocalPlaylist("lp" + System.currentTimeMillis().toString(36), name.trim().ifBlank { "My playlist" }, entries = listOfNotNull(first))
        save(listOf(p) + _all.value)
        return p
    }

    /** Adds [e] unless it's already there. Returns false if it was. */
    fun add(id: String, e: LocalEntry): Boolean {
        var added = false
        save(_all.value.map { p -> if (p.id != id || p.entries.any { it.key == e.key }) p else { added = true; p.copy(entries = p.entries + e) } })
        return added
    }

    fun remove(id: String, key: String) = save(_all.value.map { p -> if (p.id == id) p.copy(entries = p.entries.filter { it.key != key }) else p })
    fun rename(id: String, name: String) = save(_all.value.map { p -> if (p.id == id) p.copy(name = name.trim().ifBlank { p.name }) else p })
    fun delete(id: String) = save(_all.value.filter { it.id != id })
}
