package app.wave.android.ui.screens

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.wave.android.WaveApp
import app.wave.android.data.Track
import app.wave.android.player.PlayerState
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.EqualizerBars
import app.wave.android.ui.components.PillButton
import app.wave.android.ui.components.WaveMark
import app.wave.android.ui.components.siteLink
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

// ── lyrics parsing (LRC timestamps optional) ───────────────────────────────
data class LyricLine(val timeMs: Long?, val text: String)

private val LRC_TAG = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

/** Parses plain lyrics, or synced LRC lyrics such as "[01:23.45] line". */
fun parseLyrics(raw: String): List<LyricLine> {
    val timed = mutableListOf<LyricLine>()
    val plain = mutableListOf<LyricLine>()
    raw.lines().forEach { line ->
        val tags = LRC_TAG.findAll(line).toList()
        val text = line.replace(LRC_TAG, "").trim()
        if (tags.isNotEmpty()) {
            tags.forEach { m ->
                val min = m.groupValues[1].toLong(); val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3].let { if (it.isEmpty()) 0L else it.padEnd(3, '0').take(3).toLong() }
                if (text.isNotEmpty()) timed += LyricLine(min * 60_000 + sec * 1000 + frac, text)
            }
        } else if (text.isNotEmpty() && !text.startsWith("[")) plain += LyricLine(null, text)
    }
    return if (timed.isNotEmpty()) timed.sortedBy { it.timeMs } else plain
}

/** Full-screen lyrics: the current line big and sharp, the rest soft and dim, on the artwork's colour. */
@Composable
fun LyricsScreen(state: PlayerState, track: Track, art: Color, onClose: () -> Unit, onShare: () -> Unit) {
    val player = WaveApp.instance.player
    val lines = remember(track.id, track.lyrics) { parseLyrics(track.lyrics) }
    val timed = lines.any { it.timeMs != null }
    val current = if (lines.isEmpty()) -1 else if (timed) {
        lines.indexOfLast { (it.timeMs ?: 0) <= state.positionMs }.coerceAtLeast(0)
    } else (state.progress * lines.size).toInt().coerceIn(0, lines.lastIndex)
    val list = rememberLazyListState()
    LaunchedEffect(current) { if (current >= 0) list.animateScrollToItem((current - 1).coerceAtLeast(0)) }
    BackHandler(onBack = onClose)

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(art, Wave.Forest950, .82f), Wave.Forest950)))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Close lyrics", tint = Wave.White, modifier = Modifier.size(30.dp)) }
                Artwork(track.artwork_url, track.id, Modifier.size(44.dp), RoundedCornerShape(10.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(track.title, color = Wave.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist_name, color = Wave.White.copy(alpha = .7f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                IconButton(onClick = onShare) { Icon(Icons.Rounded.IosShare, "Share", tint = Wave.White) }
            }
            if (lines.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No lyrics for this song yet", color = Wave.White.copy(alpha = .7f), style = MaterialTheme.typography.titleMedium)
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 40.dp)) {
                    items(lines.size) { i ->
                        val d = abs(i - current)
                        val active = i == current
                        Text(
                            lines[i].text,
                            color = Wave.White.copy(alpha = if (active) 1f else if (d == 1) .45f else .28f),
                            fontSize = if (active) 32.sp else 28.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(vertical = 10.dp)
                                .blur(if (active || Build.VERSION.SDK_INT < 31) 0.dp else (1.5f * d.coerceAtMost(3)).dp)
                                .clickable(enabled = timed) { lines[i].timeMs?.let { ms -> if (state.durationMs > 0) player.seekTo(ms.toFloat() / state.durationMs) } },
                        )
                    }
                }
                if (!timed) Text("These lyrics aren't timed, so they scroll with the song's progress.", color = Wave.White.copy(alpha = .5f),
                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 28.dp))
            }
            // progress + controls
            Box(Modifier.padding(horizontal = 28.dp, vertical = 12.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Wave.White.copy(alpha = .2f))) {
                Box(Modifier.fillMaxWidth(state.progress).height(3.dp).background(Wave.Electric))
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                GlassKey(Icons.Rounded.SkipPrevious, "Previous", player::previous)
                Spacer(Modifier.width(18.dp))
                GlassKey(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.isPlaying) "Pause" else "Play", player::toggle, big = true)
                Spacer(Modifier.width(18.dp))
                GlassKey(Icons.Rounded.SkipNext, "Next", player::next)
            }
        }
    }
}

@Composable
private fun GlassKey(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, big: Boolean = false) {
    val s = if (big) 72.dp else 56.dp
    Box(
        Modifier.size(s).clip(RoundedCornerShape(if (big) 24.dp else 20.dp)).background(if (big) Wave.Electric else Wave.Glass)
            .border(1.dp, if (big) Wave.Electric else Wave.GlassBorder, RoundedCornerShape(if (big) 24.dp else 20.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (big) Wave.Ink else Wave.White, modifier = Modifier.size(if (big) 36.dp else 28.dp)) }
}

// ── share card ──────────────────────────────────────────────────────────
private fun shareLink(t: Track): String? = if (t.isExternal) t.external_url else siteLink("Track", t.id)

/** The card itself — designed for Instagram Stories (9:16). */
@Composable
private fun ShareCard(t: Track, art: Color) {
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(art, Wave.Forest900, .80f), Wave.Forest950)))
            .padding(22.dp),
    ) {
        // soft colour blob behind the title, like the reference card
        Box(Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(1f).offset(y = (-10).dp).clip(RoundedCornerShape(48))
            .background(Brush.radialGradient(listOf(art.copy(alpha = .55f), Color.Transparent))))
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WaveMark(unit = 9.dp)
                Spacer(Modifier.weight(1f))
                EqualizerBars(true, Modifier.size(18.dp))
            }
            Spacer(Modifier.weight(1f))
            Artwork(t.artwork_url, t.id, Modifier.align(Alignment.End).size(96.dp).graphicsLayer { rotationZ = 8f }.shadow(14.dp, RoundedCornerShape(14.dp)), RoundedCornerShape(14.dp))
            Spacer(Modifier.height(14.dp))
            Text("LISTENING NOW ON WAVE", color = Wave.Electric, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(6.dp))
            Text(t.title, color = Wave.White, fontFamily = FontFamily.Serif, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text("— " + t.artist_name, color = Wave.White.copy(alpha = .85f), fontFamily = FontFamily.Serif, fontSize = 17.sp, maxLines = 1)
            if (t.source == "audius") Text("on Audius", color = Wave.White.copy(alpha = .55f), fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text(shareLink(t)?.removePrefix("https://") ?: "Wave · Independent music", color = Wave.White.copy(alpha = .6f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareCardSheet(t: Track, art: Color, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    var status by remember { mutableStateOf<String?>(null) }

    suspend fun render(): Bitmap = layer.toImageBitmap().asAndroidBitmap()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Wave.Forest950) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Share to your Story", color = Wave.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth(.66f).aspectRatio(9f / 16f).clip(RoundedCornerShape(24.dp))
                    .drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) },
            ) { ShareCard(t, art) }
            Spacer(Modifier.height(16.dp))
            PillButton("Share image", {
                scope.launch {
                    runCatching { shareBitmap(context, render(), t) }.onFailure { status = "Couldn't create the image." }
                }
            }, Modifier.fillMaxWidth(), icon = Icons.Rounded.IosShare)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Save image", {
                    scope.launch { status = runCatching { saveBitmap(context, render(), t); "Saved to Pictures/Wave" }.getOrElse { "Couldn't save the image." } }
                }, Modifier.weight(1f), primary = false, icon = Icons.Rounded.Download, enabled = Build.VERSION.SDK_INT >= 29)
                PillButton("Copy link", {
                    val link = shareLink(t)
                    if (link != null) { clipboard.setText(AnnotatedString(link)); status = "Link copied" } else status = "No link for this song yet"
                }, Modifier.weight(1f), primary = false, icon = Icons.Rounded.ContentCopy)
            }
            status?.let { Spacer(Modifier.height(10.dp)); Text(it, color = Wave.Electric, style = MaterialTheme.typography.labelLarge) }
            Text("Pick Instagram, then Story, in the share menu.", color = Wave.Faint, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

private suspend fun shareBitmap(context: Context, bmp: Bitmap, t: Track) {
    val file = withContext(Dispatchers.IO) {
        File(context.cacheDir, "shared").apply { mkdirs() }.resolve("wave-share.png").also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        shareLink(t)?.let { putExtra(Intent.EXTRA_TEXT, "${t.title} — ${t.artist_name}\n$it") }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

private suspend fun saveBitmap(context: Context, bmp: Bitmap, t: Track) = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < 29) error("unsupported")
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "Wave - ${t.title.take(40)}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Wave")
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("no uri")
    context.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

