package app.wave.android.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import app.wave.android.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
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
@Serializable data class SpDevice(val id: String? = null, val is_active: Boolean = false, val name: String = "", val type: String = "", val is_restricted: Boolean = false)
@Serializable data class SpDevices(val devices: List<SpDevice> = emptyList())
@Serializable data class SpContext(val uri: String? = null, val type: String? = null)
@Serializable data class SpPlayback(
    val device: SpDevice? = null, val is_playing: Boolean = false, val progress_ms: Long? = null, val item: SpTrack? = null,
    val shuffle_state: Boolean = false, val repeat_state: String = "off", val context: SpContext? = null,
)
@Serializable data class SpPlayHistory(val track: SpTrack? = null, val played_at: String? = null)
@Serializable data class SpRecent(val items: List<SpPlayHistory> = emptyList())
@Serializable data class SpUser(val id: String = "", val display_name: String? = null, val images: List<SpImage> = emptyList())
@Serializable private data class SpToken(val access_token: String, val token_type: String = "Bearer", val expires_in: Int = 3600, val refresh_token: String? = null, val scope: String? = null)
@Serializable private data class SpError(val error: SpErrorBody? = null)
@Serializable private data class SpErrorBody(val status: Int = 0, val message: String = "", val reason: String? = null)

class SpotifyException(val status: Int, message: String, val reason: String? = null) : Exception(message)

/**
 * Spotify connection using the Authorization Code with PKCE flow — no client
 * secret is ever in the app. Wave reads your library (search, Liked Songs,
 * playlists, recently played) and, with Premium, controls playback through
 * Spotify Connect: the audio is played by the Spotify app on this phone,
 * while Wave shows the player and sends play/pause/skip/seek.
 *
 * 1. beginLogin() makes a code_verifier + S256 code_challenge + state, saves the
 *    verifier/state, and returns the accounts.spotify.com/authorize URL.
 * 2. Spotify redirects to SPOTIFY_REDIRECT_URI → MainActivity → handleCallback().
 * 3. The code is exchanged at /api/token (with code_verifier) for an access
 *    token (1 h) + refresh token; accessToken() refreshes automatically.
 */
class Spotify(context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("wave_spotify", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true; isLenient = true }
    private val refreshLock = Mutex()

    val clientId: String = BuildConfig.SPOTIFY_CLIENT_ID
    val redirectUri: String = BuildConfig.SPOTIFY_REDIRECT_URI
    val isConfigured: Boolean get() = clientId.isNotBlank() && redirectUri.isNotBlank()

    private val _connected = MutableStateFlow(prefs.getString(K_REFRESH, null) != null)
    val connected: StateFlow<Boolean> = _connected

    /** Redirects waiting to be exchanged (from the loopback listener or a wave-spotify-login:// link). */
    val incoming = MutableStateFlow<Uri?>(null)

    /** Sign-in progress, shown on screen: true while Wave swaps Spotify's code for tokens. */
    val loginBusy = MutableStateFlow(false)
    /** The last sign-in error, shown on screen (null when fine). */
    val loginError = MutableStateFlow<String?>(null)
    /** Bumped each time a sign-in completes, so the UI can move on. */
    val loginDone = MutableStateFlow(0)
    private var finishing: Job? = null

    /**
     * Finish sign-in in the app's own scope, so leaving and returning from the browser
     * (which can rebuild the screen) never cancels the token exchange halfway.
     */
    fun finishLogin(uri: Uri) {
        if (finishing?.isActive == true) return
        finishing = scope.launch {
            loginBusy.value = true
            loginError.value = null
            handleCallback(uri)
                .onSuccess { loginDone.value++ }
                .onFailure { loginError.value = it.message ?: "Spotify sign-in failed." }
            loginBusy.value = false
        }
    }

    /** True once the user has connected with the playback permissions (older connections need a reconnect). */
    val canControl: Boolean get() = prefs.getString(K_SCOPE, "").orEmpty().contains("user-modify-playback-state")

    private val isLoopback get() = redirectUri.startsWith("http://127.0.0.1")
    private var listener: Job? = null
    private var socket: ServerSocket? = null

    /**
     * Loopback redirect (RFC 8252): while the user signs in, listen on 127.0.0.1 on
     * this phone. Spotify's redirect lands here; we answer with a small page that
     * sends the browser back to Wave, and hand the code to [incoming].
     * Returns the exact redirect_uri to use (the registered port, or a free one —
     * Spotify accepts any port for loopback + PKCE as long as the path matches).
     */
    private fun startLoopback(): String {
        stopLoopback()
        val base = Uri.parse(redirectUri)
        val path = base.path ?: "/callback"
        val wanted = if (base.port > 0) base.port else 0
        val server = runCatching { ServerSocket(wanted, 1, InetAddress.getByName("127.0.0.1")) }
            .getOrElse { ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")) }
        server.soTimeout = 10 * 60 * 1000 // give up after 10 minutes
        socket = server
        val redirect = "http://127.0.0.1:${server.localPort}$path"
        listener = scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val client = server.accept()
                    // One bad connection (a browser preconnect that sends nothing, a favicon) must not stop the listener.
                    val handled = runCatching { client.use { c ->
                        c.soTimeout = 15_000
                        val line = c.getInputStream().bufferedReader().readLine().orEmpty() // GET /callback?code=…&state=… HTTP/1.1
                        val target = line.split(' ').getOrNull(1).orEmpty()
                        val ours = target.startsWith(path) && (target.contains("code=") || target.contains("error="))
                        // Start the token exchange first: even if the browser drops the page, sign-in still completes.
                        if (ours) finishLogin(Uri.parse("http://127.0.0.1$target"))
                        val html = if (ours) DONE_PAGE else "<html><body>Not found</body></html>"
                        val bytes = html.toByteArray()
                        runCatching { c.getOutputStream().apply {
                            write(("HTTP/1.1 ${if (ours) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                "Content-Length: ${bytes.size}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n").toByteArray())
                            write(bytes); flush()
                        } }
                        ours
                    } }.getOrDefault(false)
                    if (handled) return@launch
                }
            } catch (e: SocketTimeoutException) {
            } catch (e: Exception) {
            } finally {
                runCatching { server.close() }
            }
        }
        return redirect
    }

    private fun stopLoopback() {
        listener?.cancel(); listener = null
        runCatching { socket?.close() }; socket = null
    }

    // ── step 3 + 4: PKCE verifier/challenge and the authorize URL ─────────
    fun beginLogin(): Uri {
        val verifier = randomUrlSafe(64)          // 86 chars, within the 43–128 limit
        val challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        val state = randomUrlSafe(16)
        loginError.value = null
        val redirect = if (isLoopback) startLoopback() else redirectUri
        prefs.edit().putString(K_VERIFIER, verifier).putString(K_STATE, state).putString(K_REDIRECT, redirect).apply()
        return Uri.parse(AUTHORIZE).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", redirect)
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .build()
    }

    /** True for the callback URI that the redirect (or the website bounce page) opens. */
    fun isCallback(uri: Uri): Boolean = uri.scheme == CALLBACK_SCHEME ||
        (redirectUri.startsWith("https://") && uri.toString().startsWith(redirectUri.substringBefore('?')))

    /** wave://spotify-done — the loopback page's "back to Wave" link; nothing to do but show the app. */
    fun isReturnLink(uri: Uri): Boolean = uri.scheme == "wave" && uri.host == "spotify-done"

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
        val usedRedirect = prefs.getString(K_REDIRECT, null) ?: redirectUri
        val token = tokenRequest(
            FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", usedRedirect)
                .add("client_id", clientId)
                .add("code_verifier", verifier)
                .build(),
        )
        prefs.edit().remove(K_VERIFIER).remove(K_STATE).remove(K_REDIRECT).apply()
        stopLoopback()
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
            .apply { t.scope?.let { putString(K_SCOPE, it) } }
            .apply()
        _connected.value = prefs.getString(K_REFRESH, null) != null || t.refresh_token != null
    }

    fun disconnect() {
        stopLoopback()
        synchronized(cache) { cache.clear() }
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
    @Volatile private var quotaExceededUntil = 0L
    private val cache = object : LinkedHashMap<String, Pair<Long, String>>(32, .75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, String>>?) = size > 40
    }

    private suspend fun get(path: String, params: Map<String, String> = emptyMap(), cached: Boolean = true): String =
        request("GET", path, params, null, cached)

    /** PUT/POST to the Player API. Returns nothing; throws [SpotifyException] (reason NO_ACTIVE_DEVICE when nothing is playing). */
    private suspend fun send(method: String, path: String, params: Map<String, String> = emptyMap(), body: String? = null) {
        request(method, path, params, body ?: "", cached = false)
    }

    private suspend fun request(method: String, path: String, params: Map<String, String>, body: String?, cached: Boolean, attempt: Int = 0, refreshed: Boolean = false): String {
        if (System.currentTimeMillis() < quotaExceededUntil)
            throw SpotifyException(429, "Wave has used its Spotify quota for now. Spotify features will come back later.")
        val url = (API + path).toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        // Short cache to stay within Spotify's quotas (no long-term storage of Spotify content).
        if (cached) synchronized(cache) { cache[url.toString()]?.let { (at, b) -> if (System.currentTimeMillis() - at < 60_000) return b } }
        val token = accessToken()
        val resp = withContext(Dispatchers.IO) {
            val rb = Request.Builder().url(url).header("Authorization", "Bearer $token")
            if (method != "GET") rb.method(method, (body ?: "").toRequestBody("application/json".toMediaType()))
            http.newCall(rb.build()).execute().use {
                Triple(it.code, it.body?.string().orEmpty(), it.header("Retry-After"))
            }
        }
        val (code, text, retryAfter) = resp
        if (code in 200..299) { if (cached) synchronized(cache) { cache[url.toString()] = System.currentTimeMillis() to text }; return text }
        if (code == 401 && !refreshed) { accessToken(forceRefresh = true); return request(method, path, params, body, cached, attempt, true) }
        if (code == 429) {
            if (text.contains("QUOTA_EXCEEDED")) {
                quotaExceededUntil = System.currentTimeMillis() + 60 * 60 * 1000 // stop calling; don't auto-retry
                throw SpotifyException(429, "Wave has used its Spotify quota for now. Spotify features will come back later.")
            }
            val wait = (retryAfter?.toLongOrNull() ?: 2L).coerceIn(1, 15)
            if (attempt < 3) { delay(wait * 1000); return request(method, path, params, body, cached, attempt + 1, refreshed) }
            throw SpotifyException(429, "Spotify is busy right now. Try again in a minute.")
        }
        val err = runCatching { json.decodeFromString(SpError.serializer(), text).error }.getOrNull()
        val msg = err?.message
        if (path.startsWith("/me/player") && code == 404)
            throw SpotifyException(404, "Open Spotify on this phone once, then try again.", "NO_ACTIVE_DEVICE")
        if (path.startsWith("/me/player") && code == 403)
            throw SpotifyException(403, msg ?: "Spotify didn't allow that. Playback control needs Spotify Premium.", err?.reason)
        throw SpotifyException(code, when (code) {
            401 -> "Your Spotify connection expired. Please connect again."
            403 -> "Spotify refused access. Usually this means your Spotify account isn't on the app's User Management list, " +
                "the app owner's Premium has lapsed, or a permission is missing. Reconnecting can fix the last one."
            404 -> "That isn't available on Spotify."
            in 500..599 -> "Spotify is having trouble right now. Try again shortly."
            else -> msg ?: "Spotify request failed ($code)."
        })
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

    // ── Player (Spotify Connect, Premium) ─────────────────────────────────
    /** Current playback, or null when nothing is playing anywhere (204). Never cached. */
    suspend fun playback(): SpPlayback? {
        val b = get("/me/player", cached = false)
        return if (b.isBlank()) null else json.decodeFromString(SpPlayback.serializer(), b)
    }
    suspend fun devices(): List<SpDevice> = json.decodeFromString(SpDevices.serializer(), get("/me/player/devices", cached = false)).devices
    suspend fun recentlyPlayed(limit: Int = 20): List<SpTrack> =
        json.decodeFromString(SpRecent.serializer(), get("/me/player/recently-played", mapOf("limit" to limit.coerceIn(1, 50).toString())))
            .items.mapNotNull { it.track }.distinctBy { it.id }

    /** Play a list of track URIs, or a context (playlist/album) starting at a track. */
    suspend fun play(uris: List<String>? = null, contextUri: String? = null, offsetUri: String? = null, deviceId: String? = null, positionMs: Long? = null) {
        val parts = buildList {
            contextUri?.let { add("\"context_uri\":${jstr(it)}") }
            uris?.let { u -> add("\"uris\":[" + u.take(100).joinToString(",") { jstr(it) } + "]") }
            offsetUri?.let { add("\"offset\":{\"uri\":${jstr(it)}}") }
            positionMs?.let { add("\"position_ms\":$it") }
        }
        send("PUT", "/me/player/play", deviceId?.let { mapOf("device_id" to it) } ?: emptyMap(), if (parts.isEmpty()) "" else "{" + parts.joinToString(",") + "}")
    }
    suspend fun resume() = send("PUT", "/me/player/play")
    suspend fun pause() = send("PUT", "/me/player/pause")
    suspend fun next() = send("POST", "/me/player/next")
    suspend fun previous() = send("POST", "/me/player/previous")
    suspend fun seek(ms: Long) = send("PUT", "/me/player/seek", mapOf("position_ms" to ms.coerceAtLeast(0).toString()))
    suspend fun shuffle(on: Boolean) = send("PUT", "/me/player/shuffle", mapOf("state" to on.toString()))
    suspend fun repeat(mode: String) = send("PUT", "/me/player/repeat", mapOf("state" to mode))
    suspend fun transfer(deviceId: String, play: Boolean) = send("PUT", "/me/player", body = "{\"device_ids\":[${jstr(deviceId)}],\"play\":$play}")

    private fun jstr(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun randomUrlSafe(bytes: Int): String = base64Url(ByteArray(bytes).also { SecureRandom().nextBytes(it) })
    private fun base64Url(b: ByteArray): String = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    companion object {
        const val CALLBACK_SCHEME = "wave-spotify-login"
        private const val AUTHORIZE = "https://accounts.spotify.com/authorize"
        private const val TOKEN = "https://accounts.spotify.com/api/token"
        private const val API = "https://api.spotify.com/v1"
        private val DONE_PAGE = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Wave · Spotify</title><style>body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#FFFFFF;color:#0B0D14;font:16px system-ui,sans-serif;text-align:center}
a{display:inline-block;margin-top:18px;padding:14px 26px;border-radius:99px;background:#1F4BFF;color:#FFFFFF;font-weight:700;text-decoration:none}</style></head>
<body><div><h2>Spotify connected</h2><p>You can go back to Wave now.</p><a href="wave://spotify-done">Back to Wave</a></div>
<script>setTimeout(function(){location.href='wave://spotify-done'},300)</script></body></html>"""
        private const val SCOPES = "user-read-private user-library-read playlist-read-private playlist-read-collaborative " +
            "user-read-playback-state user-modify-playback-state user-read-currently-playing user-read-recently-played"
        private const val K_VERIFIER = "code_verifier"; private const val K_STATE = "state"; private const val K_REDIRECT = "redirect_used"
        private const val K_SCOPE = "granted_scope"; private const val K_ACCESS = "access_token"; private const val K_REFRESH = "refresh_token"; private const val K_EXPIRES = "expires_at"
    }
}
