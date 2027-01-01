package app.wave.android

import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import android.app.Application
import app.wave.android.data.ApiException
import app.wave.android.data.Me
import app.wave.android.data.Session
import app.wave.android.data.Spotify
import app.wave.android.data.SpotifyPlayer
import app.wave.android.data.Track
import app.wave.android.data.WaveApi
import app.wave.android.player.PlayerController
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class WaveApp : Application(), ImageLoaderFactory {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var session: Session; private set
    lateinit var api: WaveApi; private set
    lateinit var player: PlayerController; private set
    lateinit var account: Account; private set
    lateinit var spotify: Spotify; private set
    lateinit var spotifyPlayer: SpotifyPlayer; private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        session = Session(this)
        api = WaveApi(session)
        player = PlayerController(this, api, appScope)
        account = Account(api, session, appScope)
        spotify = Spotify(this, appScope)
        spotifyPlayer = SpotifyPlayer(this, spotify, appScope)
        spotifyPlayer.onStart = { player.pause() }
        account.refresh()
        app.wave.android.data.LocalPlaylists.init(this)
        // The widget follows the song and whether it's playing (not every tick of the progress line).
        appScope.launch {
            kotlinx.coroutines.flow.combine(player.state, spotifyPlayer.state) { _, _ -> app.wave.android.widget.NowPlaying.now().copy(progress = 0f) }
                .distinctUntilChanged()
                .collectLatest { kotlinx.coroutines.delay(400); app.wave.android.widget.WaveWidget.refresh(this@WaveApp) }
        }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .crossfade(true)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.2).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("artwork")).maxSizeBytes(150L * 1024 * 1024).build() }
        .build()

    companion object {
        lateinit var instance: WaveApp; private set
    }
}

/** Signed-in account state shared by every screen. */
class Account(private val api: WaveApi, private val session: Session, private val scope: CoroutineScope) {
    private val _me = MutableStateFlow<Me?>(null)
    val me: StateFlow<Me?> = _me
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    /** Bumped whenever likes/playlists/follows change so lists can reload. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version
    fun changed() { _version.value++ }

    val signedIn get() = session.token.value != null

    fun refresh() {
        if (session.token.value == null) { _me.value = null; return }
        scope.launch {
            _loading.value = true
            try {
                _me.value = api.me()
            } catch (e: ApiException) {
                if (e.status == 401) _me.value = null
            } finally {
                _loading.value = false
            }
        }
    }

    /** Called with the token handed back by the website's AppAuth page. */
    suspend fun signInWithToken(token: String): Result<Me> {
        session.set(token)
        return try {
            val me = api.me()
            _me.value = me
            changed()
            Result.success(me)
        } catch (e: Exception) {
            session.set(null)
            _me.value = null
            Result.failure(e)
        }
    }

    fun signOut() {
        session.set(null)
        _me.value = null
        changed()
    }

    fun update(me: Me) { _me.value = me }

    /** Optimistic like toggle with server confirmation. */
    fun toggleLike(track: Track, onResult: (Track) -> Unit = {}) {
        scope.launch {
            runCatching { api.toggleLike(track.id) }.onSuccess { r ->
                val t = track.copy(liked = r.liked, like_count = r.like_count)
                WaveApp.instance.player.updateTrack(t)
                onResult(t)
                changed()
            }
        }
    }
}
