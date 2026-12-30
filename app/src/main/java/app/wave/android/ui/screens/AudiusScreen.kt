package app.wave.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wave.android.WaveApp
import app.wave.android.data.Audius
import app.wave.android.data.Audius.toWave
import app.wave.android.data.AuPlaylist
import app.wave.android.data.AuUser
import app.wave.android.data.Track
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.Chip
import app.wave.android.ui.components.EmptyState
import app.wave.android.ui.components.LoadContent
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.MediaCard
import app.wave.android.ui.components.PillButton
import app.wave.android.ui.components.SectionHeader
import app.wave.android.ui.components.TrackRow
import app.wave.android.ui.components.WaveLoader
import app.wave.android.ui.components.formatCount
import app.wave.android.ui.components.glass
import app.wave.android.ui.components.openExternal
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.delay

private val AUDIUS_PURPLE = Color(0xFFCC0FE0) // used only for the small "Audius" credit dot

/** Small credit chip shown with Audius content. */
@Composable
fun AudiusBadge(modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(50)).background(Wave.Glass).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(AUDIUS_PURPLE))
        Spacer(Modifier.width(5.dp))
        Text("Audius", color = Wave.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

/** A list of Audius tracks using Wave's own rows and player. */
@Composable
private fun AudiusTrackList(tracks: List<Track>, from: String, bottomPadding: Dp, header: (@Composable () -> Unit)? = null) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val state by app.player.state.collectAsState()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        if (header != null) item { header() }
        if (tracks.isEmpty()) item { EmptyState("Nothing here yet", "Try another genre or search.") }
        items(tracks.size) { i ->
            val t = tracks[i]
            TrackRow(
                t, onClick = { app.player.play(tracks, i, from) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                number = i + 1,
                subtitle = "${t.artist_name} · ${formatCount(t.play_count)} plays",
                isCurrent = state.current?.id == t.id, isPlaying = state.isPlaying,
                onMore = { nav.trackActions(t) },
            )
        }
        item { AudiusCredit() }
    }
}

@Composable
fun AudiusCredit() {
    Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        AudiusBadge()
        Spacer(Modifier.width(8.dp))
        Text("Music by independent artists on Audius", color = Wave.Faint, style = MaterialTheme.typography.labelSmall)
    }
}

private sealed interface AuView {
    data object Main : AuView
    data class Artist(val user: AuUser) : AuView
    data class Playlist(val playlist: AuPlaylist) : AuView
}

@Composable
fun AudiusScreen(bottomPadding: Dp, initialGenre: String? = null) {
    val nav = LocalNav.current
    var view by remember { mutableStateOf<AuView>(AuView.Main) }
    var tab by rememberSaveable { mutableStateOf("Trending") }

    if (view != AuView.Main) BackHandler { view = AuView.Main }

    Column(Modifier.fillMaxSize()) {
        ScreenTitleBar("Audius", { if (view != AuView.Main) view = AuView.Main else nav.back() })
        when (val v = view) {
            is AuView.Artist -> AudiusArtist(v.user, bottomPadding)
            is AuView.Playlist -> AudiusPlaylist(v.playlist, bottomPadding)
            AuView.Main -> {
                Text(
                    "Free, full-length music from independent artists on Audius — played right here in Wave.",
                    color = Wave.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("Trending", "Search", "Playlists")) { t -> Chip(t, tab == t) { tab = t } }
                }
                Spacer(Modifier.height(8.dp))
                when (tab) {
                    "Trending" -> AudiusTrending(bottomPadding, initialGenre)
                    "Search" -> AudiusSearch(bottomPadding, { view = AuView.Artist(it) }, { view = AuView.Playlist(it) })
                    else -> AudiusTrendingPlaylists(bottomPadding) { view = AuView.Playlist(it) }
                }
            }
        }
    }
}

@Composable
private fun AudiusTrending(bottomPadding: Dp, initialGenre: String? = null) {
    var genre by rememberSaveable { mutableStateOf(initialGenre) }
    val page = rememberLoad("au-trending", genre) { Audius.trending(genre).map { it.toWave() } }
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Chip("All genres", genre == null) { genre = null } }
        items(Audius.GENRES) { g -> Chip(g, genre == g) { genre = g } }
    }
    Spacer(Modifier.height(8.dp))
    LoadContent(page) { tracks ->
        AudiusTrackList(tracks, "Trending on Audius" + (genre?.let { " · $it" } ?: ""), bottomPadding) {
            if (tracks.isNotEmpty()) Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Play", { WaveApp.instance.player.play(tracks, 0, "Trending on Audius") }, icon = Icons.Rounded.PlayArrow)
                PillButton("Shuffle", { WaveApp.instance.player.playShuffled(tracks, "Trending on Audius") }, primary = false, icon = Icons.Rounded.Shuffle)
            }
        }
    }
}

@Composable
private fun AudiusSearch(bottomPadding: Dp, onArtist: (AuUser) -> Unit, onPlaylist: (AuPlaylist) -> Unit) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val state by app.player.state.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var users by remember { mutableStateOf<List<AuUser>>(emptyList()) }
    var lists by remember { mutableStateOf<List<AuPlaylist>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(q) {
        if (q.isBlank()) { tracks = emptyList(); users = emptyList(); lists = emptyList(); error = null; return@LaunchedEffect }
        delay(350); loading = true; error = null
        runCatching { Audius.searchTracks(q.trim()).map { it.toWave() } }.onSuccess { tracks = it }.onFailure { error = it.message }
        runCatching { Audius.searchUsers(q.trim()) }.onSuccess { users = it.take(12) }
        runCatching { Audius.searchPlaylists(q.trim()) }.onSuccess { lists = it.take(12) }
        loading = false
    }
    Row(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(52.dp).glass(RoundedCornerShape(50), strong = true).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = Wave.Muted)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (q.isEmpty()) Text("Search Audius", color = Wave.Faint, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(q, { q = it }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Wave.White),
                cursorBrush = SolidColor(Wave.Electric), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), modifier = Modifier.fillMaxWidth())
        }
        if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Rounded.Close, "Clear", tint = Wave.Muted) }
    }
    Spacer(Modifier.height(8.dp))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        when {
            q.isBlank() -> item { EmptyState("Search independent music", "Find songs, artists and playlists from Audius.") }
            loading && tracks.isEmpty() && users.isEmpty() -> item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { WaveLoader() } }
            error != null && tracks.isEmpty() -> item { EmptyState("Audius search failed", error ?: "") }
            tracks.isEmpty() && users.isEmpty() && lists.isEmpty() -> item { EmptyState("No results on Audius", "Try a different search.") }
            else -> {
                if (users.isNotEmpty()) {
                    item { SectionHeader("Artists") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(users, key = { it.id }) { u ->
                                MediaCard(u.name, "${formatCount(u.follower_count)} followers", u.profile_picture?.medium, u.id, onClick = { onArtist(u) }, width = 110.dp, circle = true)
                            }
                        }
                    }
                }
                if (tracks.isNotEmpty()) {
                    item { SectionHeader("Songs") }
                    items(tracks.size) { i ->
                        val t = tracks[i]
                        TrackRow(t, onClick = { app.player.play(tracks, i, "Audius · ${q.trim()}") }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            isCurrent = state.current?.id == t.id, isPlaying = state.isPlaying, onMore = { nav.trackActions(t) })
                    }
                }
                if (lists.isNotEmpty()) {
                    item { SectionHeader("Playlists") }
                    items(lists, key = { "p" + it.id }) { p -> PlaylistRow(p) { onPlaylist(p) } }
                }
                item { AudiusCredit() }
            }
        }
    }
}

@Composable
private fun PlaylistRow(p: AuPlaylist, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(p.artwork?.medium, p.id, Modifier.size(56.dp), RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(p.playlist_name, color = Wave.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${if (p.is_album) "Album" else "Playlist"} · ${p.user.name} · ${p.track_count} songs", color = Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
    }
}

@Composable
private fun AudiusTrendingPlaylists(bottomPadding: Dp, onOpen: (AuPlaylist) -> Unit) {
    val page = rememberLoad("au-tpl") { Audius.trendingPlaylists() }
    LoadContent(page) { lists ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            if (lists.isEmpty()) item { EmptyState("No playlists right now", "Check back soon.") }
            items(lists, key = { it.id }) { p -> PlaylistRow(p) { onOpen(p) } }
            item { AudiusCredit() }
        }
    }
}

@Composable
private fun AudiusArtist(u: AuUser, bottomPadding: Dp) {
    val context = LocalContext.current
    val page = rememberLoad("au-user-" + u.id) { Audius.userTracks(u.id).map { it.toWave() } }
    LoadContent(page) { tracks ->
        AudiusTrackList(tracks, u.name, bottomPadding) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(u.profile_picture?.medium, u.id, Modifier.size(88.dp), CircleShape, icon = Icons.Rounded.Person)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(u.name, color = Wave.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 2)
                        Text("@${u.handle} · ${formatCount(u.follower_count)} followers", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                        AudiusBadge(Modifier.padding(top = 4.dp))
                    }
                }
                u.bio?.takeIf { it.isNotBlank() }?.let { Text(it, color = Wave.White.copy(alpha = .85f), style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp)) }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (tracks.isNotEmpty()) PillButton("Play", { WaveApp.instance.player.play(tracks, 0, u.name) }, icon = Icons.Rounded.PlayArrow)
                    PillButton("Follow on Audius", { openExternal(context, u.url) }, primary = false, icon = Icons.Rounded.OpenInNew)
                }
            }
        }
    }
}

@Composable
private fun AudiusPlaylist(p: AuPlaylist, bottomPadding: Dp) {
    val context = LocalContext.current
    val page = rememberLoad("au-pl-" + p.id) { Audius.playlistTracks(p.id).map { it.toWave() } }
    LoadContent(page) { tracks ->
        AudiusTrackList(tracks, p.playlist_name, bottomPadding) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(p.artwork?.medium, p.id, Modifier.size(110.dp), RoundedCornerShape(20.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.playlist_name, color = Wave.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 2)
                        Text("${p.user.name} · ${tracks.size} songs", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                        AudiusBadge(Modifier.padding(top = 4.dp))
                    }
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (tracks.isNotEmpty()) PillButton("Play", { WaveApp.instance.player.play(tracks, 0, p.playlist_name) }, icon = Icons.Rounded.PlayArrow)
                    TextButton(onClick = { openExternal(context, p.url) }) { Text("Open on Audius", color = Wave.Muted) }
                }
            }
        }
    }
}

/** Home-screen strip: "Trending on Audius". */
@Composable
fun AudiusHomeStrip() {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val page = rememberLoad("au-home") { Audius.trending().take(12).map { it.toWave() } }
    val tracks = page.value ?: return
    if (tracks.isEmpty()) return
    Column {
        SectionHeader("Trending on Audius", action = "See all", onAction = { nav.route("audius") })
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(tracks.size) { i ->
                val t = tracks[i]
                MediaCard(t.title, t.artist_name, t.artwork_url, t.id, onClick = { app.player.play(tracks, i, "Trending on Audius") })
            }
        }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { AudiusBadge() }
    }
}
