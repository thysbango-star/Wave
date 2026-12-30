package app.wave.android.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.wave.android.data.ApiException
import app.wave.android.data.Track
import app.wave.android.data.WaveApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PlayerState(
    val queue: List<Track> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val volume: Float = 1f,
    val playingFrom: String = "",
    val message: String? = null,
) {
    val current: Track? get() = queue.getOrNull(index)
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * Wave's player. Only Wave-hosted audio (via signed stream URLs from the backend)
 * and the listener's own on-device files are ever played here — never Spotify.
 */
class PlayerController(
    private val context: Context,
    private val api: WaveApi,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    private var controller: MediaController? = null
    private val connectLock = Mutex()
    private var ticker: Job? = null
    private var queue: List<Track> = emptyList()
    private val refreshedOnce = mutableSetOf<String>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync()

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.mediaId ?: return
            val idx = controller?.currentMediaItemIndex ?: -1
            queue.getOrNull(idx)?.let { app.wave.android.WaveApp.instance.session.pushHistory(it) }
            if (!id.startsWith(LOCAL_PREFIX) && !id.contains(':')) scope.launch { api.recordPlay(id) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val c = controller ?: return
            val item = c.currentMediaItem ?: return
            val id = item.mediaId
            // Signed URLs expire; fetch a fresh one once per item, then give up.
            if (!id.startsWith(LOCAL_PREFIX) && !id.contains(':') && refreshedOnce.add(id)) {
                val idx = c.currentMediaItemIndex
                val pos = c.currentPosition
                scope.launch {
                    runCatching {
                        val url = api.streamUrls(listOf(id))[id]?.url ?: error("gone")
                        val track = queue.getOrNull(idx) ?: return@launch
                        c.replaceMediaItem(idx, track.toMediaItem(url))
                        c.prepare()
                        c.seekTo(idx, pos)
                        c.play()
                    }.onFailure { flash("This track isn't available right now.") }
                }
            } else {
                flash("Playback problem — skipping.")
                if (c.hasNextMediaItem()) { c.seekToNextMediaItem(); c.prepare(); c.play() }
            }
        }
    }

    private suspend fun ensure(): MediaController = connectLock.withLock {
        controller?.let { return it }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val c = MediaController.Builder(context, token).buildAsync().await()
        c.addListener(listener)
        controller = c
        // Re-attach to a session that kept playing while the UI was gone.
        if (queue.isEmpty() && c.mediaItemCount > 0) {
            queue = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toTrack() }
        }
        sync()
        startTicker()
        c
    }

    fun connect() { scope.launch { runCatching { ensure() } } }

    fun release() {
        ticker?.cancel()
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val c = controller
                if (c != null && c.isPlaying) {
                    _state.update { it.copy(positionMs = c.currentPosition, durationMs = c.duration.coerceAtLeast(0)) }
                }
                delay(400)
            }
        }
    }

    private fun sync() {
        val c = controller ?: return
        _state.update {
            it.copy(
                queue = queue,
                index = if (c.mediaItemCount == 0) -1 else c.currentMediaItemIndex,
                isPlaying = c.isPlaying,
                isBuffering = c.playbackState == Player.STATE_BUFFERING,
                positionMs = c.currentPosition,
                durationMs = c.duration.coerceAtLeast(0),
                shuffle = c.shuffleModeEnabled,
                repeatMode = c.repeatMode,
                volume = c.volume,
            )
        }
    }

    private fun flash(msg: String) {
        _state.update { it.copy(message = msg) }
        scope.launch { delay(3500); _state.update { s -> if (s.message == msg) s.copy(message = null) else s } }
    }

    /** Play a list (album, playlist, search results…) starting at [startIndex]. */
    fun play(tracks: List<Track>, startIndex: Int = 0, from: String = "") {
        if (tracks.isEmpty()) return
        scope.launch {
            try {
                val c = ensure()
                val remoteIds = tracks.filter { it.isWave }.map { it.id }.distinct()
                val urls = if (remoteIds.isEmpty()) emptyMap() else api.streamUrls(remoteIds).mapValues { it.value.url }
                val playable = tracks.filter { !it.isWave || urls.containsKey(it.id) }
                if (playable.isEmpty()) { flash("These tracks aren't available to play."); return@launch }
                val startId = tracks.getOrNull(startIndex)?.id
                val start = playable.indexOfFirst { it.id == startId }.coerceAtLeast(0)
                queue = playable
                refreshedOnce.clear()
                c.setMediaItems(playable.map { it.toMediaItem(urls[it.id]) }, start, 0L)
                c.prepare()
                c.play()
                _state.update { it.copy(playingFrom = from) }
                sync()
            } catch (e: ApiException) {
                flash(e.message ?: "Couldn't start playback.")
            } catch (e: Exception) {
                flash("Couldn't start playback.")
            }
        }
    }

    fun playShuffled(tracks: List<Track>, from: String = "") {
        if (tracks.isEmpty()) return
        scope.launch {
            val c = runCatching { ensure() }.getOrNull() ?: return@launch
            c.shuffleModeEnabled = true
            play(tracks, tracks.indices.random(), from)
        }
    }

    fun enqueue(track: Track, next: Boolean) {
        scope.launch {
            try {
                val c = ensure()
                if (c.mediaItemCount == 0) { play(listOf(track)); return@launch }
                val url = if (!track.isWave) null else api.streamUrls(listOf(track.id))[track.id]?.url
                if (track.isWave && url == null) { flash("That track isn't available."); return@launch }
                val at = if (next) c.currentMediaItemIndex + 1 else c.mediaItemCount
                queue = queue.toMutableList().apply { add(at.coerceAtMost(size), track) }
                c.addMediaItem(at, track.toMediaItem(url))
                flash(if (next) "Playing next" else "Added to queue")
                sync()
            } catch (e: Exception) {
                flash("Couldn't add to queue.")
            }
        }
    }

    fun removeFromQueue(index: Int) {
        val c = controller ?: return
        if (index !in queue.indices || index == c.currentMediaItemIndex) return
        queue = queue.toMutableList().apply { removeAt(index) }
        c.removeMediaItem(index)
        sync()
    }

    fun pause() { controller?.pause() }
    fun toggle() { controller?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_ENDED) it.seekTo(0, 0); it.play() } } }
    fun next() { controller?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() } }
    fun previous() { controller?.seekToPrevious() }
    fun skipTo(index: Int) { controller?.let { it.seekTo(index, 0); it.play() } }
    fun seekTo(fraction: Float) {
        val c = controller ?: return
        val d = c.duration
        if (d > 0) {
            val pos = (d * fraction).toLong()
            c.seekTo(pos)
            _state.update { it.copy(positionMs = pos) }
        }
    }
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
    fun setVolume(v: Float) { controller?.volume = v.coerceIn(0f, 1f); sync() }

    /** Keep queue copies in sync after a like/edit elsewhere in the app. */
    fun updateTrack(t: Track) {
        if (queue.none { it.id == t.id }) return
        queue = queue.map { if (it.id == t.id) t.copy(local_uri = it.local_uri) else it }
        _state.update { it.copy(queue = queue) }
    }

    fun clear() {
        controller?.let { it.stop(); it.clearMediaItems() }
        queue = emptyList()
        sync()
    }

    private fun Track.toMediaItem(url: String?): MediaItem {
        val extras = Bundle().apply {
            putString("artist_id", artist_id)
            putString("album_id", album_id)
            putBoolean("explicit", explicit)
            putInt("duration", duration_sec)
            putString("lyrics", lyrics)
            putString("source", source)
            putString("direct_url", direct_url)
            putString("external_url", external_url)
            putString("external_artist_url", external_artist_url)
        }
        val meta = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist_name)
            .setAlbumTitle(album_title)
            .setGenre(genre)
            .setArtworkUri(artwork_url?.let(Uri::parse))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setExtras(extras)
            .build()
        val mediaId = if (isLocal) "$LOCAL_PREFIX$id" else id
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(Uri.parse(local_uri ?: direct_url ?: url))
            .setMediaMetadata(meta)
            .build()
    }

    private fun MediaItem.toTrack(): Track {
        val m = mediaMetadata
        val ex = m.extras
        val local = mediaId.startsWith(LOCAL_PREFIX)
        return Track(
            id = mediaId.removePrefix(LOCAL_PREFIX),
            title = m.title?.toString() ?: "",
            artist_name = m.artist?.toString() ?: "",
            album_title = m.albumTitle?.toString(),
            genre = m.genre?.toString(),
            artwork_url = m.artworkUri?.toString(),
            artist_id = ex?.getString("artist_id") ?: "",
            album_id = ex?.getString("album_id"),
            explicit = ex?.getBoolean("explicit") ?: false,
            duration_sec = ex?.getInt("duration") ?: 0,
            lyrics = ex?.getString("lyrics") ?: "",
            local_uri = if (local) localConfiguration?.uri?.toString() else null,
            source = ex?.getString("source") ?: "wave",
            direct_url = ex?.getString("direct_url"),
            external_url = ex?.getString("external_url"),
            external_artist_url = ex?.getString("external_artist_url"),
        )
    }

    companion object { const val LOCAL_PREFIX = "local:" }
}
