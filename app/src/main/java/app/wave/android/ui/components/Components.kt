package app.wave.android.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explicit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wave.android.BuildConfig
import app.wave.android.data.Album
import app.wave.android.data.Artist
import app.wave.android.data.Playlist
import app.wave.android.data.Track
import app.wave.android.ui.theme.Wave
import coil.compose.SubcomposeAsyncImage
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.sin

// ── navigation hooks available to every screen ──────────────────────────────
class Nav(
    val track: (String) -> Unit,
    val artist: (String) -> Unit,
    val album: (String) -> Unit,
    val playlist: (String) -> Unit,
    val genre: (String) -> Unit,
    val route: (String) -> Unit,
    val back: () -> Unit,
    val signIn: () -> Unit,
    val trackActions: (Track) -> Unit,
)

val LocalNav = staticCompositionLocalOf<Nav> { error("Nav not provided") }

// ── async loading helper ───────────────────────────────────────────────────
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

class Loaded<T>(val state: Load<T>, val reload: () -> Unit) {
    val value: T? get() = (state as? Load.Ready<T>)?.value
}

@Composable
fun <T> rememberLoad(vararg keys: Any?, block: suspend () -> T): Loaded<T> {
    var state by remember(*keys) { mutableStateOf<Load<T>>(Load.Loading) }
    var tick by remember(*keys) { mutableIntStateOf(0) }
    LaunchedEffect(*keys, tick) {
        state = try {
            Load.Ready(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (state is Load.Ready) state else Load.Failed(e.message ?: "Something went wrong.")
        }
    }
    return Loaded(state) { tick++ }
}

@Composable
fun <T> LoadContent(
    loaded: Loaded<T>,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    when (val s = loaded.state) {
        Load.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { WaveLoader() }
        is Load.Failed -> ErrorState(s.message, modifier, onRetry = loaded.reload)
        is Load.Ready -> content(s.value)
    }
}

// ── visual primitives ──────────────────────────────────────────────────────
fun Modifier.glass(shape: Shape = RoundedCornerShape(20.dp), strong: Boolean = false): Modifier =
    this.clip(shape)
        .background(if (strong) Wave.GlassStrong else Wave.Glass)
        .border(1.dp, Wave.GlassBorder, shape)

/** Floating frosted-glass surface (nav bar, mini-player): tinted translucent fill, top sheen, hairline edge. */
fun Modifier.frosted(shape: Shape): Modifier =
    this.shadow(18.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
        .clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0xE61C3227), Color(0xF00D1A13))))
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = .07f), .5f to Color.Transparent))
        .border(1.dp, Color.White.copy(alpha = .13f), shape)

/** Deterministic gradient for items without artwork — never a grey box. */
fun seedGradient(seed: String): Brush {
    val h = abs(seed.hashCode())
    val palettes = listOf(
        listOf(Color(0xFF174A2E), Color(0xFF3DF27A)),
        listOf(Color(0xFF0B2016), Color(0xFF2C7A4E)),
        listOf(Color(0xFF1B3B2B), Color(0xFFB5F5C8)),
        listOf(Color(0xFF102A1E), Color(0xFF7BD389)),
        listOf(Color(0xFF0A1A12), Color(0xFF22C55E)),
    )
    val p = palettes[h % palettes.size]
    return Brush.linearGradient(p)
}

@Composable
fun Artwork(
    url: String?,
    seed: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    icon: ImageVector = Icons.Rounded.MusicNote,
) {
    Box(modifier.clip(shape).background(seedGradient(seed)), contentAlignment = Alignment.Center) {
        if (url.isNullOrBlank()) {
            Icon(icon, null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.fillMaxSize(0.38f))
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = { Icon(icon, null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.fillMaxSize(0.38f)) },
            )
        }
    }
}

/** Wave's signature motif: the logo pills, bouncing as an equaliser. */
@Composable
fun EqualizerBars(playing: Boolean, modifier: Modifier = Modifier.size(18.dp), color: Color = Wave.Electric) {
    val t by rememberInfiniteTransition(label = "eq").animateFloat(
        0f, (2 * Math.PI).toFloat(),
        infiniteRepeatable(tween(1100), RepeatMode.Restart), label = "eqT",
    )
    Canvas(modifier) {
        val n = 4
        val gap = size.width * 0.1f
        val w = (size.width - gap * (n - 1)) / n
        val base = floatArrayOf(0.48f, 0.28f, 0.78f, 1f)
        for (i in 0 until n) {
            val f = if (playing) (0.35f + 0.65f * (0.5f + 0.5f * sin(t * (1f + i * 0.35f) + i * 1.3f))) else base[i]
            val h = (size.height * f).coerceAtLeast(w)
            drawRoundRect(color, Offset(i * (w + gap), (size.height - h) / 2f), Size(w, h), CornerRadius(w / 2, w / 2))
        }
    }
}

/** The Wave wordmark: four pills + dot, letters knocked out. */
@Composable
fun WaveMark(modifier: Modifier = Modifier, unit: Dp = 12.dp, pill: Color = Wave.White, ink: Color = Wave.Forest950, dot: Color = Wave.Electric) {
    val heights = floatArrayOf(1.73f, 1f, 2.81f, 3.62f)
    val letters = listOf("W", "A", "V", "E")
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(unit * 0.1f)) {
        heights.forEachIndexed { i, h ->
            Box(
                Modifier.width(unit).height(unit * h).clip(RoundedCornerShape(50)).background(pill),
                contentAlignment = Alignment.Center,
            ) {
                Text(letters[i], color = ink, fontWeight = FontWeight.Black, fontSize = (unit.value * 0.5f).sp, maxLines = 1)
            }
        }
        Box(Modifier.size(unit * 0.5f).clip(CircleShape).background(dot))
    }
}

@Composable
fun WaveLoader(modifier: Modifier = Modifier) {
    EqualizerBars(playing = true, modifier = modifier.size(36.dp))
}

@Composable
fun MusicianBadge(modifier: Modifier = Modifier, compact: Boolean = false) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Wave.Electric.copy(alpha = 0.16f)).padding(horizontal = if (compact) 6.dp else 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Verified, null, tint = Wave.Electric, modifier = Modifier.size(if (compact) 12.dp else 14.dp))
        if (!compact) {
            Spacer(Modifier.width(4.dp))
            Text("Wave Musician", color = Wave.Electric, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ExplicitTag() {
    Icon(Icons.Rounded.Explicit, "Explicit", tint = Wave.Muted, modifier = Modifier.size(16.dp))
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = Wave.White, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(action, style = MaterialTheme.typography.labelLarge, color = Wave.Muted, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onAction).padding(8.dp))
        }
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    loading: Boolean = false,
) {
    val bg = when {
        !enabled -> Wave.Glass
        primary -> Wave.Electric
        else -> Wave.GlassStrong
    }
    val fg = when {
        !enabled -> Wave.Faint
        primary -> Wave.Ink
        else -> Wave.White
    }
    Row(
        modifier
            .height(52.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(color = fg, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        } else {
            if (icon != null) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = fg, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Wave.Ink else Wave.White,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Wave.Electric else Wave.Glass)
            .border(1.dp, if (selected) Color.Transparent else Wave.GlassBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

// ── rows & cards ────────────────────────────────────────────────────────────
@Composable
fun TrackRow(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    number: Int? = null,
    subtitle: String? = null,
    onMore: (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(20.dp)
    val bg = if (isCurrent) Modifier.clip(shape).background(Wave.Electric) else Modifier.glass(shape)
    val fg = if (isCurrent) Wave.Ink else Wave.White
    val fg2 = if (isCurrent) Wave.Ink.copy(alpha = 0.7f) else Wave.Muted
    Row(
        modifier
            .fillMaxWidth()
            .then(bg)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Text("$number", color = fg2, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(28.dp))
        }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(track.title, color = fg, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (track.explicit) { ExplicitTag(); Spacer(Modifier.width(4.dp)) }
                Text(subtitle ?: track.artist_name, color = fg2, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (track.status != null && track.status != "published") StatusTag(track.status)
        }
        trailing?.invoke(this)
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Artwork(track.artwork_url, track.id, Modifier.fillMaxSize(), RoundedCornerShape(14.dp))
            if (isCurrent) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    EqualizerBars(isPlaying, Modifier.size(22.dp))
                }
            }
        }
        if (onMore != null) {
            IconButton(onClick = onMore) { Icon(Icons.Rounded.MoreVert, "More", tint = fg2) }
        } else {
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
fun StatusTag(status: String) {
    val (label, color) = when (status) {
        "draft" -> "Draft" to Wave.Warning
        "private" -> "Private" to Wave.Muted
        "taken_down" -> "Taken down" to Wave.Danger
        "published" -> "Public" to Wave.Electric
        else -> status to Wave.Muted
    }
    Text(label, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
}

@Composable
fun MediaCard(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    seed: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 160.dp,
    circle: Boolean = false,
    musician: Boolean = false,
) {
    Column(modifier.width(width).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(bottom = 4.dp)) {
        Artwork(
            artworkUrl, seed,
            Modifier.fillMaxWidth().aspectRatio(1f),
            if (circle) CircleShape else RoundedCornerShape(20.dp),
            icon = if (circle) Icons.Rounded.Person else Icons.Rounded.MusicNote,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp)) {
            Text(title, color = Wave.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (musician) { Spacer(Modifier.width(4.dp)); MusicianBadge(compact = true) }
        }
        Text(subtitle, color = Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp))
    }
}

@Composable
fun TrackCarousel(tracks: List<Track>, from: String, onPlay: (List<Track>, Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(tracks.size) { i ->
            val t = tracks[i]
            MediaCard(t.title, t.artist_name, t.artwork_url, t.id, onClick = { onPlay(tracks, i) })
        }
    }
}

@Composable
fun AlbumCarousel(albums: List<Album>) {
    val nav = LocalNav.current
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(albums, key = { it.id }) { a ->
            MediaCard(a.title, "${typeLabel(a.type)} · ${a.artist_name}", a.artwork_url, a.id, onClick = { nav.album(a.id) })
        }
    }
}

@Composable
fun PlaylistCarousel(playlists: List<Playlist>) {
    val nav = LocalNav.current
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(playlists, key = { it.id }) { p ->
            MediaCard(p.name, "${p.track_count} songs · ${p.owner_name}", p.artwork_url, p.id, onClick = { nav.playlist(p.id) })
        }
    }
}

@Composable
fun ArtistCarousel(artists: List<Artist>) {
    val nav = LocalNav.current
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(artists, key = { it.id }) { a ->
            MediaCard(
                a.display_name, "${formatCount(a.follower_count)} followers", a.avatar_url, a.id,
                onClick = { nav.artist(a.id) }, width = 120.dp, circle = true,
                musician = a.is_musician,
            )
        }
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EqualizerBars(playing = false, modifier = Modifier.size(40.dp), color = Wave.Forest500)
        Spacer(Modifier.height(16.dp))
        Text(title, color = Wave.White, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(body, color = Wave.Muted, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            PillButton(action, onAction, primary = false)
        }
    }
}

@Composable
fun ErrorState(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    EmptyState("Couldn't load this", message, modifier, if (onRetry != null) "Try again" else null, onRetry)
}

// ── formatting & intents ───────────────────────────────────────────────────
fun formatDuration(sec: Int): String = if (sec <= 0) "–:––" else "%d:%02d".format(sec / 60, sec % 60)
fun formatMs(ms: Long): String = formatDuration((ms / 1000).toInt()).let { if (ms <= 0) "0:00" else it }
fun formatTotal(sec: Int): String {
    val h = sec / 3600; val m = (sec % 3600) / 60
    return if (h > 0) "$h hr $m min" else "$m min"
}
fun formatCount(n: Long): String = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0).replace(".0M", "M")
    n >= 1_000 -> "%.1fK".format(n / 1_000.0).replace(".0K", "K")
    else -> n.toString()
}
fun typeLabel(type: String) = when (type) { "ep" -> "EP"; "single" -> "Single"; else -> "Album" }

fun siteLink(page: String, id: String): String? =
    BuildConfig.WAVE_SITE_URL.takeIf { it.isNotBlank() }?.let { "$it/$page?id=${Uri.encode(id)}" }

fun share(context: Context, title: String, url: String?) {
    if (url == null) return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, "$title on Wave\n$url")
    }
    context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun openExternal(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun openInTab(context: Context, url: String) {
    runCatching {
        CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(0xFF0B2016.toInt()).build())
            .setShowTitle(true)
            .build()
            .launchUrl(context, Uri.parse(url))
    }.onFailure { openExternal(context, url) }
}
