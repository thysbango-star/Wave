package app.wave.android.ui.screens

import app.wave.android.data.Lyrics
import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.palette.graphics.Palette
import app.wave.android.WaveApp
import app.wave.android.player.PlayerState
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.EqualizerBars
import app.wave.android.ui.components.ExplicitTag
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.formatMs
import app.wave.android.ui.components.frosted
import app.wave.android.ui.components.glass
import app.wave.android.ui.components.openExternal
import app.wave.android.ui.components.share
import app.wave.android.ui.components.siteLink
import app.wave.android.ui.theme.Wave
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult

// ── mini player ─────────────────────────────────────────────────────────────
@Composable
fun MiniPlayer(state: PlayerState, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val t = state.current ?: return
    val app = WaveApp.instance
    val player = app.player
    val nav = LocalNav.current
    val shape = RoundedCornerShape(26.dp)
    Box(modifier.fillMaxWidth().frosted(shape).clickable(onClick = onExpand)) {
        Row(Modifier.padding(start = 8.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(t.artwork_url, t.id, Modifier.size(48.dp), RoundedCornerShape(14.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(t.title, color = Wave.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist_name + if (t.source == "audius") " · Audius" else "", color = Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (t.isWave) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Wave.White.copy(alpha = .10f))
                        .clickable { if (!app.account.signedIn) nav.signIn() else app.account.toggleLike(t) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (t.liked) Icon(Icons.Rounded.CheckCircle, "Liked", tint = Wave.Electric, modifier = Modifier.size(24.dp))
                    else Icon(Icons.Rounded.AddCircleOutline, "Like", tint = Wave.White, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(8.dp))
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Wave.Electric).clickable(onClick = player::toggle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.isPlaying) "Pause" else "Play", tint = Wave.Ink, modifier = Modifier.size(24.dp))
            }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 22.dp).fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(Wave.GlassStrong)) {
            Box(Modifier.fillMaxWidth(state.progress).fillMaxHeight().background(Wave.Electric))
        }
    }
}

// ── artwork colour ──────────────────────────────────────────────────────────
@Composable
fun rememberArtworkColor(url: String?, fallback: Color = Wave.Forest700): Color {
    val context = LocalContext.current
    // Not keyed on the url: the colour fades from the last song's to the new one, never through dark green.
    var color by remember { mutableStateOf(fallback) }
    LaunchedEffect(url) {
        if (url.isNullOrBlank()) return@LaunchedEffect
        runCatching {
            val req = ImageRequest.Builder(context).data(url).allowHardware(false).size(96).build()
            val result = context.imageLoader.execute(req)
            val bmp = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching
            val p = Palette.from(bmp).generate()
            val argb = p.getVibrantColor(p.getDominantColor(fallback.toArgbSafe()))
            // keep it moody: darken so white text always reads well
            color = Color(argb)
        }
    }
    return animateColorAsState(color, tween(700), label = "artColor").value
}

private fun Color.toArgbSafe(): Int = android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

// ── full-screen player ─────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayer(state: PlayerState, onCollapse: () -> Unit) {
    val t = state.current ?: return
    val app = WaveApp.instance
    val player = app.player
    val nav = LocalNav.current
    val context = LocalContext.current
    val art = rememberArtworkColor(t.artwork_url)
    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    val found by androidx.compose.runtime.produceState("", t.id, t.title) {
        value = if (t.lyrics.isBlank()) Lyrics.find(t.title, t.artist_name, t.album_title, t.duration_sec) else ""
    }
    val lyrics = t.lyrics.ifBlank { found }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var dragTotal by remember { mutableFloatStateOf(0f) }

    BackHandler(onBack = onCollapse)

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to lerp(art, Wave.Forest950, 0.78f), 0.6f to Wave.Forest950, 1f to Wave.Forest950)),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            // header
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp).pointerInput(Unit) {
                    // swipe the header down to close
                    detectVerticalDragGestures(
                        onDragEnd = { if (dragTotal > 120f) onCollapse(); dragTotal = 0f },
                        onDragCancel = { dragTotal = 0f },
                    ) { _, dy -> dragTotal = (dragTotal + dy).coerceAtLeast(0f) }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onCollapse) { Icon(Icons.Rounded.KeyboardArrowDown, "Close player", tint = Wave.White, modifier = Modifier.size(30.dp)) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (state.playingFrom.isNotBlank()) "PLAYING FROM" else "NOW PLAYING", color = Wave.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                    if (state.playingFrom.isNotBlank()) Text(state.playingFrom, color = Wave.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { if (!t.isLocal) nav.trackActions(t) }) { Icon(Icons.Rounded.MoreHoriz, "More", tint = Wave.White) }
            }

            Spacer(Modifier.height(24.dp))
            // artwork in a glass frame
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(34.dp))
                    .background(Wave.Glass)
                    .border(1.dp, Wave.GlassBorder, RoundedCornerShape(34.dp))
                    .padding(8.dp),
            ) {
                Artwork(t.artwork_url, t.id, Modifier.fillMaxSize(), RoundedCornerShape(28.dp))
            }

            Spacer(Modifier.height(32.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = Wave.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (t.explicit) { ExplicitTag(); Spacer(Modifier.width(4.dp)) }
                        Text(
                            t.artist_name, color = Wave.White.copy(alpha = 0.8f), style = MaterialTheme.typography.titleMedium, maxLines = 1,
                            modifier = Modifier.clickable(enabled = t.artist_id.isNotBlank() || t.external_artist_url != null) {
                                if (t.artist_id.isNotBlank()) { onCollapse(); nav.artist(t.artist_id) } else t.external_artist_url?.let { openExternal(context, it) }
                            },
                        )
                    }
                }
                if (t.isWave) {
                    IconButton(onClick = {
                        if (!app.account.signedIn) nav.signIn() else app.account.toggleLike(t)
                    }) {
                        if (t.liked) Icon(Icons.Rounded.CheckCircle, "Liked", tint = Wave.Electric, modifier = Modifier.size(34.dp))
                        else Icon(Icons.Rounded.AddCircleOutline, "Like", tint = Wave.White, modifier = Modifier.size(32.dp))
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            val sliderValue = if (dragging) dragValue else state.progress
            Slider(
                value = sliderValue,
                onValueChange = { dragging = true; dragValue = it },
                onValueChangeFinished = { player.seekTo(dragValue); dragging = false },
                colors = SliderDefaults.colors(thumbColor = Wave.Electric, activeTrackColor = Wave.Electric, inactiveTrackColor = Wave.White.copy(alpha = 0.25f)),
            )
            Row(Modifier.fillMaxWidth()) {
                val pos = if (dragging) (dragValue * state.durationMs).toLong() else state.positionMs
                Text(formatMs(pos), color = Wave.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                Text("-" + formatMs((state.durationMs - pos).coerceAtLeast(0)), color = Wave.White.copy(alpha = 0.55f), style = MaterialTheme.typography.labelMedium)
            }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = player::toggleShuffle) { Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (state.shuffle) Wave.Electric else Wave.White, modifier = Modifier.size(28.dp)) }
                IconButton(onClick = player::previous, modifier = Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Wave.White, modifier = Modifier.size(44.dp)) }
                Box(
                    Modifier.size(84.dp).clip(CircleShape).background(Wave.Electric).clickable(onClick = player::toggle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.isPlaying) "Pause" else "Play", tint = Wave.Ink, modifier = Modifier.size(46.dp))
                }
                IconButton(onClick = player::next, modifier = Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipNext, "Next", tint = Wave.White, modifier = Modifier.size(44.dp)) }
                IconButton(onClick = player::cycleRepeat) {
                    Icon(
                        if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat",
                        tint = if (state.repeatMode == Player.REPEAT_MODE_OFF) Wave.White else Wave.Electric, modifier = Modifier.size(28.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PhoneAndroid, null, tint = Wave.Electric, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (t.isLocal) "On this device" else if (t.source == "audius") "From Audius · This phone" else "Wave · This phone", color = Wave.Electric, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                if (!t.isLocal) IconButton(onClick = { showShare = true }) { Icon(Icons.Rounded.Share, "Share", tint = Wave.White) }
                IconButton(onClick = { showQueue = true }) { Icon(Icons.Rounded.QueueMusic, "Queue", tint = Wave.White) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.VolumeDown, null, tint = Wave.White.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                Slider(
                    value = state.volume, onValueChange = player::setVolume, modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    colors = SliderDefaults.colors(thumbColor = Wave.White, activeTrackColor = Wave.White.copy(alpha = 0.8f), inactiveTrackColor = Wave.White.copy(alpha = 0.2f)),
                )
                Icon(Icons.Rounded.VolumeUp, null, tint = Wave.White.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
            }

            if (lyrics.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Wave.Glass)
                        .border(1.dp, Wave.GlassBorder, RoundedCornerShape(26.dp)).clickable { showLyrics = true }.padding(20.dp),
                ) {
                    Text("Lyrics", color = Wave.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Text(parseLyrics(lyrics).take(6).joinToString("\n") { it.text }, color = Wave.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
                    Text("Tap for full-screen lyrics", color = Wave.White.copy(alpha = .5f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
                }
            }
            Spacer(Modifier.height(32.dp))
        }

        state.message?.let { msg ->
            Text(
                msg, color = Wave.Ink, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp).clip(RoundedCornerShape(50)).background(Wave.White).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }

    if (showQueue) QueueSheet(state) { showQueue = false }
    if (showLyrics) LyricsScreen(state, t.copy(lyrics = lyrics), art, onClose = { showLyrics = false }, onShare = { showShare = true })
    if (showShare) ShareCardSheet(t, art) { showShare = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(state: PlayerState, onDismiss: () -> Unit) {
    val player = WaveApp.instance.player
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Wave.Forest900) {
        Text("Queue", color = Wave.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        if (state.queue.isEmpty()) {
            Text("Nothing queued.", color = Wave.Muted, modifier = Modifier.padding(20.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(state.queue, key = { i, t -> "$i-${t.id}" }) { i, t ->
                Row(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).clickable { player.skipTo(i) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(t.artwork_url, t.id, Modifier.size(44.dp), RoundedCornerShape(12.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(t.title, color = if (i == state.index) Wave.Electric else Wave.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist_name, color = Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    if (i == state.index) EqualizerBars(state.isPlaying, Modifier.size(18.dp))
                    else IconButton(onClick = { player.removeFromQueue(i) }) { Icon(Icons.Rounded.Close, "Remove", tint = Wave.Muted) }
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}
