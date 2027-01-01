package app.wave.android.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Wave's Spotify player. Audio is played by the Spotify app (Spotify Connect,
 * Premium); Wave shows the player and sends the commands. State comes from
 * GET /me/player, polled only while Wave is on screen (every 5 s while playing,
 * 20 s otherwise) with the progress bar ticking locally in between.
 */
class SpotifyPlayer(private val context: Context, private val sp: Spotify, private val scope: CoroutineScope) {

    data class UiState(
        val track: SpTrack? = null,
        val playing: Boolean = false,
        val progressMs: Long = 0,
        val durationMs: Long = 0,
        val shuffle: Boolean = false,
        val repeat: String = "off",
        val device: String? = null,
        val contextUri: String? = null,
        /** Show Wave's Spotify mini-player. */
        val active: Boolean = false,
    ) {
        val progress: Float get() = if (durationMs > 0) (progressMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        val artUrl: String? get() = track?.album?.images?.firstOrNull()?.url
        val artist: String get() = track?.artists?.joinToString(", ") { it.name }.orEmpty()
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    /** Called before Spotify starts, so Wave's own player can pause. */
    var onStart: () -> Unit = {}

    private var startedHere = false
    private var foreground = false
    private var poller: Job? = null
    private var holdUntil = 0L   // ignore stale polls right after a command

    fun setForeground(on: Boolean) {
        foreground = on
        // Back on screen: catch up at once, so the player never shows a song that already ended.
        if (on) { scope.launch { refresh() }; start() }
    }

    /**
     * Keeps Wave in step with Spotify: every 3 s while playing on screen, every 15 s in the background while a Spotify
     * song started here is playing (so the notification-less player, widgets and lock screen stay right), and at once
     * when the song should have ended. Stops in the background when nothing plays.
     */
    private fun start() {
        if (poller?.isActive == true) return
        poller = scope.launch {
            var lastPoll = 0L
            while (isActive) {
                val now = System.currentTimeMillis()
                val s = _state.value
                if (!foreground && !(s.playing && startedHere)) break
                val interval = when { !foreground -> 15_000L; s.playing -> 3_000L; else -> 20_000L }
                val ended = s.playing && s.durationMs > 0 && s.progressMs >= s.durationMs - 300
                if (sp.connected.value && sp.canControl && (now - lastPoll >= interval || (ended && now - lastPoll >= 800))) { lastPoll = now; refresh() }
                if (_state.value.playing) _state.value = _state.value.let { it.copy(progressMs = (it.progressMs + 500).coerceAtMost(it.durationMs)) }
                delay(500)
            }
            poller = null
        }
    }

    suspend fun refresh() {
        if (!sp.connected.value || !sp.canControl || System.currentTimeMillis() < holdUntil) return
        runCatching { sp.playback() }.onSuccess { pb ->
            val item = pb?.item
            if (pb == null || item == null || item.uri?.startsWith("spotify:track:") != true) {
                _state.value = _state.value.copy(playing = false, active = _state.value.active && startedHere)
                return
            }
            _state.value = UiState(
                track = item, playing = pb.is_playing, progressMs = pb.progress_ms ?: 0, durationMs = item.duration_ms,
                shuffle = pb.shuffle_state, repeat = pb.repeat_state, device = pb.device?.name, contextUri = pb.context?.uri,
                active = pb.is_playing || startedHere,
            )
        }
    }

    /** Play [tracks] starting at [index]; pass [contextUri] for a playlist/album so Spotify keeps its queue. */
    fun play(tracks: List<SpTrack>, index: Int, contextUri: String? = null) {
        val target = tracks.getOrNull(index) ?: return
        val targetUri = target.uri ?: return
        if (!sp.canControl) { _messages.tryEmit("Sign in with Spotify again once so Wave can play your music (Profile → Sign out, then Continue with Spotify)."); return }
        val wholeContext = contextUri != null && targetUri == contextUri
        onStart()
        startedHere = true
        start()
        _state.value = if (wholeContext) _state.value.copy(playing = true, active = true, contextUri = contextUri, progressMs = 0)
            else UiState(track = target, playing = true, durationMs = target.duration_ms, contextUri = contextUri, active = true, device = _state.value.device)
        holdUntil = System.currentTimeMillis() + 1500
        scope.launch {
            val from = (index - 20).coerceAtLeast(0)
            val uris = tracks.subList(from, minOf(tracks.size, from + 100)).mapNotNull { it.uri }
            suspend fun go(device: String?) =
                if (contextUri != null) sp.play(contextUri = contextUri, offsetUri = if (wholeContext) null else targetUri, deviceId = device)
                else sp.play(uris = uris, offsetUri = targetUri, deviceId = device)
            try {
                go(null)
            } catch (e: SpotifyException) {
                if (e.reason == "NO_ACTIVE_DEVICE") {
                    // Spotify isn't running: wake it quietly in the background (like a headphone play button),
                    // wait for this phone to show up as a Spotify device, then send the song to it. Wave stays on screen.
                    val device = phoneDevice() ?: wakeSpotify()
                    if (device != null) runCatching { go(device) }.onFailure { fail(it) }
                    else {
                        _messages.tryEmit("Couldn't reach the Spotify app. Is it installed and signed in? Opening it once usually fixes this.")
                        _state.value = _state.value.copy(playing = false)
                    }
                } else fail(e)
            }
            delay(1200); holdUntil = 0; refresh()
        }
    }

    private fun fail(e: Throwable) {
        _messages.tryEmit(e.message ?: "Spotify couldn't play that.")
        _state.value = _state.value.copy(playing = false)
    }

    private suspend fun phoneDevice(): String? =
        runCatching { sp.devices() }.getOrDefault(emptyList())
            .filter { !it.is_restricted && it.id != null }
            .let { d -> (d.firstOrNull { it.type.equals("Smartphone", true) } ?: d.firstOrNull())?.id }

    /** Start the Spotify app's player without opening it, then wait up to ~8 s for it to register as a device. */
    private suspend fun wakeSpotify(): String? {
        for (pkg in SPOTIFY_PACKAGES) {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                val i = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pkg)
                    .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(action, KeyEvent.KEYCODE_MEDIA_PLAY))
                runCatching { context.sendBroadcast(i) }
            }
        }
        repeat(16) {
            delay(500)
            phoneDevice()?.let { return it }
        }
        return null
    }

    private fun command(optimistic: (UiState) -> UiState, call: suspend () -> Unit) {
        _state.value = optimistic(_state.value)
        holdUntil = System.currentTimeMillis() + 1500
        scope.launch {
            runCatching { call() }.onFailure { _messages.tryEmit(it.message ?: "Spotify didn't respond.") }
            delay(450); holdUntil = 0; refresh()
            delay(900); refresh()
        }
    }

    fun toggle() {
        val s = _state.value
        if (!s.playing) onStart()
        command({ it.copy(playing = !it.playing) }) { if (s.playing) sp.pause() else sp.resume() }
    }
    fun next() = command({ it.copy(progressMs = 0) }) { sp.next() }
    fun previous() = command({ it.copy(progressMs = 0) }) { sp.previous() }
    fun seekTo(fraction: Float) {
        val ms = (_state.value.durationMs * fraction).toLong()
        command({ it.copy(progressMs = ms) }) { sp.seek(ms) }
    }
    fun toggleShuffle() { val on = !_state.value.shuffle; command({ it.copy(shuffle = on) }) { sp.shuffle(on) } }
    fun cycleRepeat() {
        val next = when (_state.value.repeat) { "off" -> "context"; "context" -> "track"; else -> "off" }
        command({ it.copy(repeat = next) }) { sp.repeat(next) }
    }

    /** Wave's own player started: pause Spotify if it's playing. */
    fun pauseIfPlaying() {
        if (_state.value.playing) command({ it.copy(playing = false) }) { sp.pause() }
    }

    fun dismiss() { startedHere = false; _state.value = _state.value.copy(active = false) }

    fun clear() { startedHere = false; _state.value = UiState() }

    fun openInSpotify(t: SpTrack) {
        val uri = t.uri ?: t.external_urls.spotify ?: return
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }.onFailure {
            t.external_urls.spotify?.let { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
    }

    private companion object {
        val SPOTIFY_PACKAGES = listOf("com.spotify.music", "com.spotify.lite")
    }
}
