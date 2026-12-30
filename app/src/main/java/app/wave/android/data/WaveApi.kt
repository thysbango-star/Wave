package app.wave.android.data

import android.content.Context
import app.wave.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiException(val status: Int, message: String) : Exception(message)

/** Stores the Base44 access token in app-private storage. */
class Session(context: Context) {
    private val prefs = context.getSharedPreferences("wave_session", Context.MODE_PRIVATE)
    private val _token = MutableStateFlow(prefs.getString(KEY, null))
    val token: StateFlow<String?> = _token

    fun set(token: String?) {
        prefs.edit().apply { if (token == null) remove(KEY) else putString(KEY, token) }.apply()
        _token.value = token
    }

    var seenWelcome: Boolean
        get() = prefs.getBoolean("seen_welcome", false)
        set(v) = prefs.edit().putBoolean("seen_welcome", v).apply()

    fun recentSearches(): List<String> =
        prefs.getString("recent_searches", "")!!.split('\n').filter { it.isNotBlank() }

    fun pushRecentSearch(q: String) {
        val list = (listOf(q.trim()) + recentSearches().filter { !it.equals(q.trim(), true) }).take(10)
        prefs.edit().putString("recent_searches", list.joinToString("\n")).apply()
    }

    fun clearRecentSearches() = prefs.edit().remove("recent_searches").apply()

    // ── listening history (on this phone; covers Wave and Audius tracks) ──
    private val hjson = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
    private val _historyVersion = MutableStateFlow(0)
    val historyVersion: StateFlow<Int> = _historyVersion

    fun history(): List<Track> = runCatching {
        hjson.decodeFromString(ListSerializer(Track.serializer()), prefs.getString("history", "[]") ?: "[]")
    }.getOrDefault(emptyList())

    fun pushHistory(t: Track) {
        if (t.isLocal || t.title.isBlank()) return
        val list = (listOf(t.copy(lyrics = "", description = "")) + history().filter { it.id != t.id }).take(40)
        prefs.edit().putString("history", hjson.encodeToString(ListSerializer(Track.serializer()), list)).apply()
        _historyVersion.value++
    }

    private companion object { const val KEY = "access_token" }
}

/**
 * Client for the shared Wave backend (Base44 functions `waveApi` + `waveUpload`).
 * The website calls exactly the same actions — see base44/API.md.
 */
class WaveApi(private val session: Session) {

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        isLenient = true
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.MINUTES)
        .build()

    val isConfigured: Boolean get() = BuildConfig.BASE44_APP_ID.isNotBlank() || BuildConfig.WAVE_FUNCTIONS_URL.isNotBlank()

    private val functionsBase: String
        get() = BuildConfig.WAVE_FUNCTIONS_URL.ifBlank {
            "${BuildConfig.BASE44_API_URL}/api/apps/${BuildConfig.BASE44_APP_ID}/functions"
        }

    private fun Request.Builder.auth(): Request.Builder {
        header("Accept", "application/json")
        if (BuildConfig.BASE44_APP_ID.isNotBlank()) header("X-App-Id", BuildConfig.BASE44_APP_ID)
        session.token.value?.let { header("Authorization", "Bearer $it") }
        return this
    }

    /** Low-level: POST {action, ...params} to waveApi and return `data`. */
    suspend fun call(action: String, params: JsonObject = JsonObject(emptyMap())): JsonElement {
        if (!isConfigured) throw ApiException(0, "Wave isn't connected to its backend yet (BASE44_APP_ID missing from this build).")
        val body = buildJsonObject {
            put("action", action)
            params.forEach { (k, v) -> put(k, v) }
        }.toString().toRequestBody(JSON)
        val req = Request.Builder().url("$functionsBase/waveApi").post(body).auth().build()
        return execute(http.newCall(req))
    }

    suspend inline fun <reified T> req(action: String, noinline build: JsonObjectBuilder.() -> Unit = {}): T {
        val data = call(action, buildJsonObject(build))
        return json.decodeFromJsonElement(data)
    }

    private suspend fun execute(call: Call): JsonElement = withContext(Dispatchers.IO) {
        val response = call.await()
        response.use { r ->
            val text = r.body?.string().orEmpty()
            val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            val ok = root?.get("ok")?.jsonPrimitive?.booleanOrNull == true
            if (!r.isSuccessful || !ok) {
                val msg = root?.get("error")?.jsonPrimitive?.contentOrNull
                    ?: when (r.code) {
                        401 -> "Please sign in to Wave."
                        403 -> "You don't have access to that."
                        404 -> "Not found."
                        else -> "Wave couldn't be reached (${r.code})."
                    }
                if (r.code == 401 && session.token.value != null) session.set(null)
                throw ApiException(r.code, msg)
            }
            root!!["data"] ?: JsonNull
        }
    }

    /** Upload through waveUpload with progress (0f..1f). Returns a cancellable handle. */
    fun upload(
        kind: String,
        fileName: String,
        mime: String,
        bytes: ByteArray,
        onProgress: (Float) -> Unit,
    ): UploadHandle {
        val fileBody = ProgressBody(bytes, mime.toMediaType(), onProgress)
        val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("kind", kind)
            .addFormDataPart("file", fileName, fileBody)
            .build()
        val req = Request.Builder().url("$functionsBase/waveUpload").post(multipart).auth().build()
        return UploadHandle(http.newCall(req))
    }

    inner class UploadHandle(private val call: Call) {
        suspend fun await(): UploadResult = json.decodeFromJsonElement(execute(call))
        fun cancel() = call.cancel()
    }

    private class ProgressBody(
        private val bytes: ByteArray,
        private val type: MediaType,
        private val onProgress: (Float) -> Unit,
    ) : RequestBody() {
        override fun contentType() = type
        override fun contentLength() = bytes.size.toLong()
        override fun writeTo(sink: BufferedSink) {
            val chunk = 64 * 1024
            var written = 0
            while (written < bytes.size) {
                val n = minOf(chunk, bytes.size - written)
                sink.write(bytes, written, n)
                written += n
                onProgress(written.toFloat() / bytes.size)
            }
        }
    }

    // ── typed helpers ───────────────────────────────────────────────────────
    suspend fun me(): Me = req("me")
    suspend fun home(): HomeFeed = req("home")
    suspend fun settings(): Settings = req("settings")
    suspend fun search(q: String, type: String = "all"): SearchResults = req("search") { put("q", q); put("type", type) }
    suspend fun suggest(q: String): List<String> = req("suggest") { put("q", q) }
    suspend fun genre(g: String): GenrePage = req("genre") { put("genre", g) }
    suspend fun track(id: String): TrackPage = req("track") { put("id", id) }
    suspend fun artist(id: String): ArtistPage = req("artist") { put("id", id) }
    suspend fun album(id: String): AlbumPage = req("album") { put("id", id) }
    suspend fun playlist(id: String): PlaylistPage = req("playlist") { put("id", id) }
    suspend fun library(): LibraryPage = req("library")
    suspend fun studio(): StudioPage = req("studio")

    suspend fun streamUrls(ids: List<String>): Map<String, StreamUrl> =
        req("streamUrls") { put("ids", stringArray(ids)) }

    suspend fun recordPlay(id: String) { runCatching { call("recordPlay", buildJsonObject { put("id", id); put("client", "android") }) } }
    suspend fun toggleLike(id: String): LikeResult = req("toggleLike") { put("id", id) }
    suspend fun toggleFollow(id: String): FollowResult = req("toggleFollow") { put("id", id) }
    suspend fun toggleSaveAlbum(id: String): SavedResult = req("toggleSaveAlbum") { put("id", id) }

    suspend fun createPlaylist(name: String, description: String, public: Boolean, trackIds: List<String> = emptyList()): Playlist =
        req("createPlaylist") {
            put("name", name); put("description", description); put("visibility", if (public) "public" else "private")
            put("track_ids", stringArray(trackIds))
        }
    suspend fun updatePlaylist(id: String, build: JsonObjectBuilder.() -> Unit): Playlist = req("updatePlaylist") { put("id", id); build() }
    suspend fun addToPlaylist(id: String, trackId: String): Playlist = req("addToPlaylist") { put("id", id); put("track_id", trackId) }
    suspend fun removeFromPlaylist(id: String, trackId: String): Playlist = req("removeFromPlaylist") { put("id", id); put("track_id", trackId) }
    suspend fun deletePlaylist(id: String) { call("deletePlaylist", buildJsonObject { put("id", id) }) }

    fun stringArray(items: List<String>): JsonElement = JsonArray(items.map { JsonPrimitive(it) })

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(
                    if (call.isCanceled()) ApiException(-1, "Cancelled") else ApiException(0, "No connection — check your internet and try again."),
                )
            }
            override fun onResponse(call: Call, response: Response) { cont.resume(response) }
        })
        cont.invokeOnCancellation { runCatching { cancel() } }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
