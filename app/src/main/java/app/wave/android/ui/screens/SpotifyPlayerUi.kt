package app.wave.android.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wave.android.WaveApp
import app.wave.android.data.SpotifyPlayer
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.ExplicitTag
import app.wave.android.ui.components.formatMs
import app.wave.android.ui.components.frosted
import app.wave.android.ui.theme.Wave

private val SPOTIFY = Color(0xFF1ED760)

@Composable
fun SpotifyMiniPlayer(state: SpotifyPlayer.UiState, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val t = state.track ?: return
    val player = WaveApp.instance.spotifyPlayer
    val shape = RoundedCornerShape(26.dp)
    Box(modifier.fillMaxWidth().frosted(shape).clickable(onClick = onExpand)) {
        Row(Modifier.padding(start = 8.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(state.artUrl, t.id ?: t.name, Modifier.size(48.dp), RoundedCornerShape(14.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(t.name, color = Wave.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(SPOTIFY))
                    Spacer(Modifier.width(5.dp))
                    Text(state.artist, color = Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Wave.Electric).clickable(onClick = player::toggle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.playing) "Pause" else "Play", tint = Wave.Ink, modifier = Modifier.size(24.dp))
            }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 22.dp).fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(Wave.GlassStrong)) {
            Box(Modifier.fillMaxWidth(state.progress).fillMaxHeight().background(Wave.Electric))
        }
    }
}

@Composable
fun SpotifyFullPlayer(state: SpotifyPlayer.UiState, onCollapse: () -> Unit) {
    val t = state.track ?: return
    val player = WaveApp.instance.spotifyPlayer
    val art = rememberArtworkColor(state.artUrl)
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var dragTotal by remember { mutableFloatStateOf(0f) }
    var showLyrics by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    BackHandler(onBack = onCollapse)
    val lyrics by androidx.compose.runtime.produceState("", t.uri) {
        value = app.wave.android.data.Lyrics.find(t.name, state.artist, t.album?.name, (t.duration_ms / 1000).toInt())
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to lerp(art, Wave.Forest950, 0.78f), 0.6f to Wave.Forest950, 1f to Wave.Forest950))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp).pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { if (dragTotal > 120f) onCollapse(); dragTotal = 0f },
                        onDragCancel = { dragTotal = 0f },
                    ) { _, dy -> dragTotal = (dragTotal + dy).coerceAtLeast(0f) }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onCollapse) { Icon(Icons.Rounded.KeyboardArrowDown, "Close player", tint = Wave.White, modifier = Modifier.size(30.dp)) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PLAYING FROM SPOTIFY", color = Wave.Muted, style = MaterialTheme.typography.labelSmall)
                    t.album?.name?.let { Text(it, color = Wave.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Spacer(Modifier.width(48.dp))
            }

            Spacer(Modifier.height(24.dp))
            Artwork(state.artUrl, t.id ?: t.name, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(28.dp))

            Spacer(Modifier.height(28.dp))
            Text(t.name, color = Wave.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (t.explicit) { ExplicitTag(); Spacer(Modifier.width(4.dp)) }
                Text(state.artist, color = Wave.Muted, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Spacer(Modifier.height(16.dp))
            Slider(
                value = if (dragging) dragValue else state.progress,
                onValueChange = { dragging = true; dragValue = it },
                onValueChangeFinished = { player.seekTo(dragValue); dragging = false },
                colors = SliderDefaults.colors(thumbColor = Wave.Electric, activeTrackColor = Wave.Electric, inactiveTrackColor = Wave.GlassStrong),
            )
            Row(Modifier.fillMaxWidth()) {
                val pos = if (dragging) (state.durationMs * dragValue).toLong() else state.progressMs
                Text(formatMs(pos), color = Wave.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                Text("-" + formatMs((state.durationMs - pos).coerceAtLeast(0)), color = Wave.Faint, style = MaterialTheme.typography.labelMedium)
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = player::toggleShuffle) { Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (state.shuffle) Wave.Electric else Wave.White, modifier = Modifier.size(28.dp)) }
                IconButton(onClick = player::previous, modifier = Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Wave.White, modifier = Modifier.size(44.dp)) }
                Box(
                    Modifier.size(84.dp).clip(CircleShape).background(Wave.Electric).clickable(onClick = player::toggle),
                    contentAlignment = Alignment.Center,
                ) { Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.playing) "Pause" else "Play", tint = Wave.Ink, modifier = Modifier.size(46.dp)) }
                IconButton(onClick = player::next, modifier = Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipNext, "Next", tint = Wave.White, modifier = Modifier.size(44.dp)) }
                IconButton(onClick = player::cycleRepeat) {
                    Icon(if (state.repeat == "track") Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat",
                        tint = if (state.repeat == "off") Wave.White else Wave.Electric, modifier = Modifier.size(28.dp))
                }
            }

            Spacer(Modifier.height(18.dp))
            // Lyrics (from LRCLIB, timed when it has them) and Add to playlist (your playlists on this phone).
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(Wave.Glass).border(1.dp, Wave.GlassBorder, RoundedCornerShape(24.dp))
                    .clickable(enabled = lyrics.isNotBlank()) { showLyrics = true }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lyrics, null, tint = if (lyrics.isNotBlank()) Wave.White else Wave.Faint, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (lyrics.isNotBlank()) "Lyrics" else "No lyrics yet", color = if (lyrics.isNotBlank()) Wave.White else Wave.Faint, style = MaterialTheme.typography.labelLarge)
                }
                Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(Wave.Glass).border(1.dp, Wave.GlassBorder, RoundedCornerShape(24.dp))
                    .clickable { adding = true }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PlaylistAdd, null, tint = Wave.White, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add to playlist", color = Wave.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }

            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Speaker, null, tint = SPOTIFY, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(state.device?.let { "Playing on $it" } ?: "Spotify", color = Wave.Muted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), maxLines = 1)
                TextButton(onClick = { player.openInSpotify(t) }) { Text("Open in Spotify", color = Wave.Muted) }
            }
        }
    }
    if (showLyrics) SpotifyLyrics(state, lyrics, art) { showLyrics = false }
    if (adding) AddToLocalSheet(app.wave.android.data.LocalEntry(sp = t)) { adding = false }
}

/** Full-screen lyrics for a Spotify song, following Spotify's playback position line by line when they're timed. */
@Composable
private fun SpotifyLyrics(state: SpotifyPlayer.UiState, raw: String, art: Color, onClose: () -> Unit) {
    val t = state.track ?: return
    val player = WaveApp.instance.spotifyPlayer
    val lines = remember(raw) { parseLyrics(raw) }
    val timed = lines.any { it.timeMs != null }
    val current = if (lines.isEmpty()) -1 else if (timed) lines.indexOfLast { (it.timeMs ?: 0) <= state.progressMs }.coerceAtLeast(0)
        else (state.progress * lines.size).toInt().coerceIn(0, lines.lastIndex)
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(current) { if (current >= 0) list.animateScrollToItem((current - 1).coerceAtLeast(0)) }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(art, Wave.Forest950, .82f), Wave.Forest950)))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Close lyrics", tint = Wave.White, modifier = Modifier.size(30.dp)) }
                Artwork(state.artUrl, t.id ?: t.name, Modifier.size(44.dp), RoundedCornerShape(10.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(t.name, color = Wave.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.artist, color = Wave.White.copy(alpha = .7f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 28.dp, vertical = 40.dp)) {
                items(lines.size) { i ->
                    val d = kotlin.math.abs(i - current)
                    Text(lines[i].text, color = Wave.White.copy(alpha = if (i == current) 1f else if (d == 1) .45f else .28f),
                        fontSize = if (i == current) 30.sp else 26.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(vertical = 10.dp).clickable(enabled = timed) {
                            lines[i].timeMs?.let { ms -> if (state.durationMs > 0) player.seekTo(ms.toFloat() / state.durationMs) }
                        })
                }
            }
            Text("Lyrics from LRCLIB", color = Wave.White.copy(alpha = .45f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 28.dp, vertical = 10.dp))
        }
    }
}
