package app.wave.android.ui.screens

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.wave.android.WaveApp
import app.wave.android.data.HomeFeed
import app.wave.android.data.Track
import app.wave.android.ui.components.AlbumCarousel
import app.wave.android.ui.components.ArtistCarousel
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.Chip
import app.wave.android.ui.components.EmptyState
import app.wave.android.ui.components.LoadContent
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.PlaylistCarousel
import app.wave.android.ui.components.SectionHeader
import app.wave.android.ui.components.TrackCarousel
import app.wave.android.ui.components.TrackRow
import app.wave.android.ui.components.WaveMark
import app.wave.android.ui.components.formatCount
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.theme.Wave
import java.util.Calendar

private val FILTERS = listOf("All", "Songs", "Albums", "Playlists", "Artists")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(bottomPadding: androidx.compose.ui.unit.Dp) {
    val app = WaveApp.instance
    val me by app.account.me.collectAsState()
    val version by app.account.version.collectAsState()
    val feed = rememberLoad(version, me?.id) { app.api.home() }
    var refreshing by remember { mutableStateOf(false) }

    PullToRefreshBox(
        isRefreshing = refreshing && feed.value != null,
        onRefresh = { refreshing = true; feed.reload() },
        modifier = Modifier.fillMaxSize(),
    ) {
        androidx.compose.runtime.LaunchedEffect(feed.state) { refreshing = false }
        LoadContent(feed) { data -> HomeContent(data, me?.display_name, bottomPadding) }
    }
}

@Composable
private fun HomeContent(feed: HomeFeed, name: String?, bottomPadding: androidx.compose.ui.unit.Dp) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val playerState by app.player.state.collectAsState()
    var filter by rememberSaveable { mutableStateOf("All") }
    var showNotice by remember { mutableStateOf(false) }
    val play: (List<Track>, Int, String) -> Unit = { list, i, from -> app.player.play(list, i, from) }
    val show = { k: String -> filter == "All" || filter == k }

    val nothingYet = feed.recent.isEmpty() && feed.new_releases.isEmpty() && feed.playlists.isEmpty() && feed.featured_artists.isEmpty()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        item {
            Row(Modifier.statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(Wave.Electric), contentAlignment = Alignment.Center) {
                    WaveMark(unit = 6.dp, pill = Wave.Ink, ink = Wave.Electric, dot = Wave.Ink)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(greeting(), color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
                    Text(name ?: "Listener", color = Wave.White, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { showNotice = true }, modifier = Modifier.size(48.dp).clip(CircleShape).background(Wave.Glass)) {
                    Box {
                        Icon(Icons.Rounded.Notifications, "Announcements", tint = Wave.White)
                        if (feed.announcement.isNotBlank()) Box(Modifier.size(8.dp).clip(CircleShape).background(Wave.Danger).align(Alignment.TopEnd))
                    }
                }
            }
        }
        item {
            Text(
                buildAnnotatedString {
                    append("Welcome to ")
                    withStyle(SpanStyle(color = Wave.Electric)) { append("Wave") }
                    append("\nIndependent Music")
                },
                color = Wave.White,
                style = MaterialTheme.typography.displayMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            )
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(FILTERS) { f -> Chip(f, filter == f) { filter = f } }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (feed.announcement.isNotBlank()) item {
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .background(Brush.horizontalGradient(listOf(Wave.Forest700, Wave.Forest800))).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Campaign, null, tint = Wave.Electric)
                Spacer(Modifier.width(12.dp))
                Text(feed.announcement, color = Wave.White, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }

        if (nothingYet) item {
            EmptyState(
                "Wave is just getting started",
                "No Wave Musicians have published yet. Until then, explore free music from independent artists on Audius below.",
                action = if (app.account.me.value?.can_publish == true) "Open Musician Studio" else null,
                onAction = { nav.route("studio") },
            )
        }

        if (show("Songs")) item { AudiusHomeStrip() }

        val heroTracks = feed.featured_tracks
        if (show("Songs") && heroTracks.isNotEmpty()) {
            item { SectionHeader("Featured on Wave") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(heroTracks.size) { i -> HeroCard(heroTracks[i]) { play(heroTracks, i, "Featured on Wave") } }
                }
            }
        }
        if (show("Albums") && feed.featured_albums.isNotEmpty()) {
            item { SectionHeader("Featured releases") }
            item { AlbumCarousel(feed.featured_albums) }
        }
        if (show("Songs") && feed.trending.isNotEmpty()) {
            item { SectionHeader("Trending on Wave") }
            val top = feed.trending.take(5)
            items(top.size) { i ->
                val t = top[i]
                TrackRow(
                    t, onClick = { play(feed.trending, i, "Trending on Wave") },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    number = i + 1,
                    subtitle = "${t.artist_name} · ${formatCount((t.weekly_plays ?: 0).toLong())} plays this week",
                    isCurrent = playerState.current?.id == t.id, isPlaying = playerState.isPlaying,
                    onMore = { nav.trackActions(t) },
                )
            }
        }
        if (show("Songs") && feed.recent.isNotEmpty()) {
            item { SectionHeader("Recently uploaded") }
            item { TrackCarousel(feed.recent, "Recently uploaded") { l, i -> play(l, i, "Recently uploaded") } }
        }
        if (show("Albums") && feed.new_releases.isNotEmpty()) {
            item { SectionHeader("New releases") }
            item { AlbumCarousel(feed.new_releases) }
        }
        if (show("Artists") && feed.featured_artists.isNotEmpty()) {
            item { SectionHeader("Featured musicians") }
            item { ArtistCarousel(feed.featured_artists) }
        }
        val playlists = (feed.featured_playlists + feed.playlists).distinctBy { it.id }
        if (show("Playlists") && playlists.isNotEmpty()) {
            item { SectionHeader("Playlists") }
            item { PlaylistCarousel(playlists) }
        }
        if (show("Songs") && feed.recommended.isNotEmpty()) {
            item { SectionHeader("Recommended for you") }
            item { TrackCarousel(feed.recommended, "Recommended") { l, i -> play(l, i, "Recommended for you") } }
        }
        if (show("Songs") && feed.recently_played.isNotEmpty()) {
            item { SectionHeader("Recently played") }
            item { TrackCarousel(feed.recently_played, "Recently played") { l, i -> play(l, i, "Recently played") } }
        }
        if (feed.genres.isNotEmpty() && filter == "All") {
            item { SectionHeader("Explore genres") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(feed.genres) { g -> GenreTile(g) { nav.genre(g) } }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showNotice) {
        AlertDialog(
            onDismissRequest = { showNotice = false },
            containerColor = Wave.Forest900,
            title = { Text("From the Wave team", color = Wave.White) },
            text = { Text(feed.announcement.ifBlank { "You're all caught up." }, color = Wave.Muted) },
            confirmButton = { TextButton(onClick = { showNotice = false }) { Text("Close", color = Wave.Electric) } },
        )
    }
}

@Composable
private fun HeroCard(t: Track, onPlay: () -> Unit) {
    val nav = LocalNav.current
    Box(Modifier.width(300.dp).height(200.dp).clip(RoundedCornerShape(28.dp)).clickable { nav.track(t.id) }) {
        Artwork(t.artwork_url, t.id, Modifier.fillMaxSize(), RoundedCornerShape(28.dp))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp).padding(end = 64.dp)) {
            Text(t.title, color = Wave.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist_name, color = Wave.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(16.dp).size(52.dp).clip(CircleShape).background(Wave.Electric).clickable(onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.PlayArrow, "Play", tint = Wave.Ink, modifier = Modifier.size(30.dp)) }
    }
}

@Composable
fun GenreTile(genre: String, onClick: () -> Unit) {
    Box(
        Modifier.width(150.dp).height(88.dp).clip(RoundedCornerShape(22.dp))
            .background(app.wave.android.ui.components.seedGradient(genre)).clickable(onClick = onClick).padding(14.dp),
    ) {
        Text(genre, color = Wave.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.BottomStart))
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning,"
    in 12..17 -> "Good afternoon,"
    else -> "Good evening,"
}
