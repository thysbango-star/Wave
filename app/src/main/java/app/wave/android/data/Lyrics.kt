package app.wave.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Lyrics for any song, from LRCLIB (lrclib.net): a free, open library of lyrics, many of them timed line by line.
 * Used when a song doesn't carry its own lyrics (Spotify songs never do). Remembered for the session.
 */
object Lyrics {
    @Serializable private data class Hit(
        val trackName: String? = null, val artistName: String? = null, val duration: Double? = null,
        val plainLyrics: String? = null, val syncedLyrics: String? = null, val instrumental: Boolean = false,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
    private val cache = HashMap<String, String>()

    /** Timed (LRC) lyrics when there are some, else plain lyrics, else "". */
    suspend fun find(title: String, artist: String, album: String? = null, durationSec: Int = 0): String {
        val key = "${title.lowercase()}|${artist.lowercase()}"
        if (title.isBlank()) return ""
        cache[key]?.let { return it }
        val found = withContext(Dispatchers.IO) {
            runCatching { exact(title, artist, album, durationSec) }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: runCatching { search(title, artist, durationSec) }.getOrNull().orEmpty()
        }
        cache[key] = found
        return found
    }

    private fun exact(title: String, artist: String, album: String?, durationSec: Int): String? {
        val u = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title).addQueryParameter("artist_name", artist)
            .apply { if (!album.isNullOrBlank()) addQueryParameter("album_name", album); if (durationSec > 0) addQueryParameter("duration", durationSec.toString()) }
            .build()
        val body = fetch(u.toString()) ?: return null
        val h = json.decodeFromString(Hit.serializer(), body)
        return pick(h)
    }

    private fun search(title: String, artist: String, durationSec: Int): String? {
        val u = "https://lrclib.net/api/search".toHttpUrl().newBuilder().addQueryParameter("track_name", title).addQueryParameter("artist_name", artist).build()
        val body = fetch(u.toString()) ?: return null
        val hits = json.decodeFromString(ListSerializer(Hit.serializer()), body)
        // The closest in length, with timed lyrics first.
        val best = hits.filter { !it.instrumental && (!it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank()) }
            .sortedWith(compareBy({ if (it.syncedLyrics.isNullOrBlank()) 1 else 0 }, { if (durationSec > 0) kotlin.math.abs((it.duration ?: 0.0) - durationSec) else 0.0 }))
            .firstOrNull() ?: return null
        return pick(best)
    }

    private fun pick(h: Hit): String? = if (h.instrumental) null else h.syncedLyrics?.takeIf { it.isNotBlank() } ?: h.plainLyrics?.takeIf { it.isNotBlank() }

    private fun fetch(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", "Wave for Android (https://github.com/thysbango-star/Wave)").build()
        http.newCall(req).execute().use { r -> return if (r.isSuccessful) r.body?.string() else null }
    }
}
