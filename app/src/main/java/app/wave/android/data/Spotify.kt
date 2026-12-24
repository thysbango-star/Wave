package app.wave.android.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import app.wave.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

// ── Spotify Web API models (only the fields Wave shows) ─────────────────────
@Serializable data class SpImage(val url: String = "", val width: Int? = null, val height: Int? = null)
@Serializable data class SpLinks(val spotify: String? = null)
@Serializable data class SpArtist(val id: String? = null, val name: String = "", val external_urls: SpLinks = SpLinks())
@Serializable data class SpAlbum(
    val id: String? = null, val name: String = "", val album_type: String? = null, val release_date: String? = null,
    val images: List<SpImage> = emptyList(), val artists: List<SpArtist> = emptyList(),
    val external_urls: SpLinks = SpLinks(), val uri: String? = null,
)
@Serializable data class SpTrack(
    val id: String? = null, val name: String = "", val artists: List<SpArtist> = emptyList(), val album: SpAlbum? = null,
    val duration_ms: Long = 0, val explicit: Boolean = false, val external_urls: SpLinks = SpLinks(), val uri: String? = null,
    val type: String? = null,
)
@Serializable data class SpOwner(val display_name: String? = null, val id: String? = null)
@Serializable data class SpCount(val total: Int = 0)
@Serializable data class SpPlaylist(
    val id: String = "", val name: String = "", val description: String? = null, val images: List<SpImage>? = null,
    val owner: SpOwner? = null, val external_urls: SpLinks = SpLinks(), val uri: String? = null,
    // Feb 2026: `tracks` was renamed to `items` on playlist objects — accept either.
    val items: SpCount? = null, val tracks: SpCount? = null,
) { val count get() = (items ?: tracks)?.total ?: 0 }
@Serializable data class SpPaging<T>(val items: List<T?> = emptyList(), val next: String? = null, val total: Int = 0, val offset: Int = 0)
@Serializable data class SpSearch(val tracks: SpPaging<SpTrack>? = null, val albums: SpPaging<SpAlbum>? = null, val playlists: SpPaging<SpPlaylist>? = null)
@Serializable data class SpSaved(val added_at: String? = null, val track: SpTrack? = null)
// Playlist items endpoint returns the entry under `item` (new) or `track` (old).
@Serializable data class SpPlaylistEntry(val added_at: String? = null, val item: SpTrack? = null, val track: SpTrack? = null) { val entry get() = item ?: track }
@Serializable data class SpUser(val id: String = "", val display_name: String? = null, val images: List<SpImage> = emptyList())
@Serializable private data class SpToken(val access_token: String, val token_type: String = "Bearer", val expires_in: Int = 3600, val refresh_token: String? = null, val scope: String? = null)
@Serializable private data class SpError(val error: SpErrorBody? = null)
@Serializable private data class SpErrorBody(val status: Int = 0, val message: String = "")

class SpotifyException(val status: Int, message: String) : Exception(message)

/**
 * Spotify connection using the Authorization Code with PKCE flow — no client
 * secret is ever in the app. Wave only reads metadata (search, Liked Songs,
 * playlists) and links out; Spotify audio always plays in the Spotify app.
 *
 * 1. beginLogin() makes a code_verifier + S256 code_challenge + state, saves the
 *    verifier/state, and returns the accounts.spotify.com/authorize URL.
 * 2. Spotify redirects to SPOTIFY_REDIRECT_URI → MainActivity → handleCallback().
 * 3. The code is exchanged at /api/token (with code_verifier) for an access
 *    token (1 h) + refresh token; accessToken() refreshes automatically.
 */
class Spotify(context: Context) {
    private val prefs = context.getSharedPreferences("wave_spotify", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true; isLenient = true }
    private val refreshLock = Mutex()

    val clientId: String = BuildConfig.SPOTIFY_CLIENT_ID
    val redirectUri: String = BuildConfig.SPOTIFY_REDIRECT_URI
    val isConfigured: Boolean get() = clientId.isNotBlank() && redirectUri.isNotBlank()

    private val _connected = MutableStateFlow(prefs.getString(K_REFRESH, null) != null)
    val connected: StateFlow<Boolean> = _connected

    // ── step 3 + 4: PKCE verifier/challenge and the authorize URL ─────────
    fun beginLogin(): Uri {
        val verifier = randomUrlSafe(64)          // 86 chars, within the 43–128 limit
        val challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        val state = randomUrlSafe(16)
        prefs.edit().putString(K_VERIFIER, verifier).putString(K_STATE, state).apply()
        return Uri.parse(AUTHORIZE).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .build()
    }

    /** True for the callback URI that the redirect (or the website bounce page) opens. */
    fun isCallback(uri: Uri): Boolean = uri.scheme == CALLBACK_SCHEME ||
        (redirectUri.startsWith("https://") && uri.toString().startsWith(redirectUri.substringBefore('?')))

    // ── step 5: exchange the code for tokens ──────────────────────────────
    suspend fun handleCallback(uri: Uri): Result<Unit> = runCatching {
        uri.getQueryParameter("error")?.let { err ->
            throw SpotifyException(0, if (err == "access_denied") "Spotify connection was cancelled." else "Spotify said: $err")
        }
        val code = uri.getQueryParameter("code") ?: throw SpotifyException(0, "Spotify didn't send an authorization code.")
        val state = uri.getQueryParameter("state")
        val expected = prefs.getString(K_STATE, null)
        val verifier = prefs.getString(K_VERIFIER, null)
        if (expected == null || verifier == null || state != expected) throw SpotifyException(0, "That sign-in link is out of date. Please connect again.")
        val token = tokenRequest(
            FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", redirectUri)
                .add("client_id", clientId)
                .add("code_verifier", verifier)
                .build(),
        )
        prefs.edit().remove(K_VERIFIER).remove(K_STATE).apply()
        save(token)
    }

    // ── step 6: refresh when expired ──────────────────────────────────────
    private suspend fun accessToken(forceRefresh: Boolean = false): String = refreshLock.withLock {
        val access = prefs.getString(K_ACCESS, null)
        val expiresAt = prefs.getLong(K_EXPIRES, 0)
        if (!forceRefresh && access != null && System.currentTimeMillis() < expiresAt - 60_000) return access
        val refresh = prefs.getString(K_REFRESH, null) ?: throw SpotifyException(401, "Connect Spotify first.")
        val token = try {
            tokenRequest(FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh).add("client_id", clientId).build())
        } catch (e: SpotifyException) {
            if (e.status == 400 || e.status == 401) disconnect()   // refresh token revoked/expired
            throw SpotifyException(401, "Your Spotify connection expired. Please connect again.")
        }
        save(token)
        token.access_token
    }

    private fun save(t: SpToken) {
        prefs.edit()
            .putString(K_ACCESS, t.access_token)
            .putLong(K_EXPIRES, System.currentTimeMillis() + t.expires_in * 1000L)
            .apply { t.refresh_token?.let { putString(K_REFRESH, it) } }   // Spotify may rotate it
            .apply()
        _connected.value = prefs.getString(K_REFRESH, null) != null || t.refresh_token != null
    }

    fun disconnect() {
        prefs.edit().clear().apply()
        _connected.value = false
    }

    private suspend fun tokenRequest(form: FormBody): SpToken = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(TOKEN).post(form).header("Content-Type", "application/x-www-form-urlencoded").build()
        http.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val desc = Regex("\"error_description\"\\s*:\\s*\"([^\"]*)\"").find(body)?.groupValues?.get(1)
                throw SpotifyException(r.code, desc ?: "Spotify sign-in failed (${r.code}).")
            }
            json.decodeFromString(SpToken.serializer(), body)
        }
    }

    // ── Web API calls ─────────────────────────────────────────────────────
    private suspend fun get(path: String, params: Map<String, String> = emptyMap(), retried: Boolean = false): String {
        val token = accessToken()
        val url = (API + path).toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val (code, body) = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build()).execute().use { it.code to it.body?.string().orEmpty() }
        }
        if (code == 401 && !retried) { accessToken(forceRefresh = true); return get(path, params, true) }
        if (code !in 200..299) {
            val msg = runCatching { json.decodeFromString(SpError.serializer(), body).error?.message }.getOrNull()
            throw SpotifyException(code, when (code) {
                403 -> "Spotify refused access. While Wave's Spotify app is on Spotify's Personal tier, only accounts added to its allow-list can connect."
                429 -> "Spotify is rate-limiting requests right now. Try again in a minute."
                else -> msg ?: "Spotify request failed ($code)."
            })
        }
        return body
    }

    suspend fun me(): SpUser = json.decodeFromString(SpUser.serializer(), get("/me"))

    /** Search is capped at 10 results per type on the Personal tier. */
    suspend fun search(q: String, types: String = "track,album,playlist", limit: Int = 10): SpSearch =
        json.decodeFromString(SpSearch.serializer(), get("/search", mapOf("q" to q, "type" to types, "limit" to limit.coerceIn(1, 10).toString())))

    suspend fun savedTracks(offset: Int = 0, limit: Int = 50): SpPaging<SpSaved> =
        json.decodeFromString(SpPaging.serializer(SpSaved.serializer()), get("/me/tracks", mapOf("limit" to limit.toString(), "offset" to offset.toString())))

    suspend fun myPlaylists(offset: Int = 0, limit: Int = 50): SpPaging<SpPlaylist> =
        json.decodeFromString(SpPaging.serializer(SpPlaylist.serializer()), get("/me/playlists", mapOf("limit" to limit.toString(), "offset" to offset.toString())))

    /** Items are returned for the user's own playlists. */
    suspend fun playlistItems(id: String, offset: Int = 0, limit: Int = 50): SpPaging<SpPlaylistEntry> =
        json.decodeFromString(SpPaging.serializer(SpPlaylistEntry.serializer()), get("/playlists/$id/items", mapOf("limit" to limit.toString(), "offset" to offset.toString())))

    private fun randomUrlSafe(bytes: Int): String = base64Url(ByteArray(bytes).also { SecureRandom().nextBytes(it) })
    private fun base64Url(b: ByteArray): String = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    companion object {
        const val CALLBACK_SCHEME = "wave-spotify-login"
        private const val AUTHORIZE = "https://accounts.spotify.com/authorize"
        private const val TOKEN = "https://accounts.spotify.com/api/token"
        private const val API = "https://api.spotify.com/v1"
        private const val SCOPES = "user-read-private user-library-read playlist-read-private playlist-read-collaborative"
        private const val K_VERIFIER = "code_verifier"; private const val K_STATE = "state"
        private const val K_ACCESS = "access_token"; private const val K_REFRESH = "refresh_token"; private const val K_EXPIRES = "expires_at"
    }
}
