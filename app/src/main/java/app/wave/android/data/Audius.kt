package app.wave.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

// ── Audius REST models (snake_case, wrapped in {"data": …}) ────────────────
@Serializable data class AuArt(
    @SerialName("150x150") val small: String? = null,
    @SerialName("480x480") val medium: String? = null,
    @SerialName("1000x1000") val large: String? = null,
    val mirrors: List<String> = emptyList(),
)
@Serializable data class AuAccess(val stream: Boolean = true)
@Serializable data class AuUser(
    val id: String = "", val name: String = "", val handle: String = "", val bio: String? = null,
    val profile_picture: AuArt? = null, val cover_photo: AuArt? = null,
    val follower_count: Long = 0, val track_count: Int = 0, val is_verified: Boolean = false,
) { val url get() = "https://audius.co/$handle" }
@Serializable data class AuTrack(
    val id: String = "", val title: String = "", val user: AuUser = AuUser(), val artwork: AuArt? = null,
    val duration: Int = 0, val genre: String? = null, val mood: String? = null, val description: String? = null,
    val permalink: String? = null, val play_count: Long = 0, val favorite_count: Long = 0,
    val is_streamable: Boolean? = null, val is_stream_gated: Boolean? = null, val access: AuAccess? = null,
    val release_date: String? = null,
) {
    /** Only free, publicly streamable tracks are shown in Wave. */
    val playable get() = is_streamable != false && is_stream_gated != true && access?.stream != false
    val url get() = "https://audius.co" + (permalink ?: "/tracks/$id")
}
@Serializable data class AuPlaylist(
    val id: String = "", val playlist_name: String = "", val user: AuUser = AuUser(), val artwork: AuArt? = null,
    val track_count: Int = 0, val is_album: Boolean = false, val permalink: String? = null, val description: String? = null,
) { val url get() = "https://audius.co" + (permalink ?: "") }
@Serializable private data class AuResp<T>(val data: T? = null)

/**
 * Client for the free, public Audius API (https://docs.audius.co).
 * Read endpoints need no key — only an app_name. Tracks stream in full in
 * Wave's own player via /v1/tracks/{id}/stream; artists are always credited.
 */
object Audius {
    const val SOURCE = "audius"
    private const val BASE = "https://api.audius.co/v1"
    private const val APP_NAME = "WAVE"

    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true; isLenient = true }

    val GENRES = listOf("Electronic", "Hip-Hop/Rap", "Lo-Fi", "R&B/Soul", "Pop", "Alternative", "Ambient", "House", "Techno", "Rock", "Jazz", "Afrobeats")

    private suspend fun <T> get(path: String, ser: KSerializer<T>, params: Map<String, String?> = emptyMap()): T = withContext(Dispatchers.IO) {
        val url = (BASE + path).toHttpUrl().newBuilder().apply {
            addQueryParameter("app_name", APP_NAME)
            params.forEach { (k, v) -> if (!v.isNullOrBlank()) addQueryParameter(k, v) }
        }.build()
        http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw ApiException(r.code, if (r.code == 429) "Audius is busy right now — try again in a moment." else "Couldn't reach Audius (${r.code}).")
            json.decodeFromString(AuResp.serializer(ser), body).data ?: throw ApiException(404, "Nothing found on Audius.")
        }
    }

    private val tracksSer = ListSerializer(AuTrack.serializer())
    private val usersSer = ListSerializer(AuUser.serializer())
    private val playlistsSer = ListSerializer(AuPlaylist.serializer())

    suspend fun trending(genre: String? = null, time: String = "week"): List<AuTrack> =
        get("/tracks/trending", tracksSer, mapOf("genre" to genre, "time" to time)).filter { it.playable }

    suspend fun searchTracks(q: String): List<AuTrack> = get("/tracks/search", tracksSer, mapOf("query" to q)).filter { it.playable }
    suspend fun searchUsers(q: String): List<AuUser> = get("/users/search", usersSer, mapOf("query" to q))
    suspend fun searchPlaylists(q: String): List<AuPlaylist> = get("/playlists/search", playlistsSer, mapOf("query" to q))
    suspend fun trendingPlaylists(): List<AuPlaylist> = get("/playlists/trending", playlistsSer, mapOf("time" to "week"))
    suspend fun userTracks(userId: String): List<AuTrack> = get("/users/$userId/tracks", tracksSer, mapOf("limit" to "50")).filter { it.playable }
    suspend fun playlistTracks(playlistId: String): List<AuTrack> = get("/playlists/$playlistId/tracks", tracksSer).filter { it.playable }

    /** Redirects to the audio; ExoPlayer follows the redirect. */
    fun streamUrl(trackId: String) = "$BASE/tracks/$trackId/stream?app_name=$APP_NAME"

    /** Converts an Audius track into Wave's Track model so the normal player, rows and queue work. */
    fun AuTrack.toWave(): Track = Track(
        id = "$SOURCE:$id",
        title = title,
        artist_id = "",
        artist_name = user.name.ifBlank { user.handle },
        genre = genre,
        description = description.orEmpty(),
        artwork_url = artwork?.medium ?: artwork?.large ?: artwork?.small,
        duration_sec = duration,
        play_count = play_count,
        like_count = favorite_count,
        release_date = release_date,
        source = SOURCE,
        direct_url = streamUrl(id),
        external_url = url,
        external_artist_url = user.url,
    )
}
