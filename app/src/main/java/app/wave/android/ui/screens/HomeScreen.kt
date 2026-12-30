package app.wave.android.ui.screens

import androidx.compose.foundation.background
import app.wave.android.ui.components.glass
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.border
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
import app.wave.android.data.SpTrack
import app.wave.android.data.Track
import app.wave.android.ui.components.Load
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
        isRefreshing = refreshing,
        onRefresh = { refreshing = true; feed.reload() },
        modifier = Modifier.fillMaxSize(),
    ) {
        androidx.compose.runtime.LaunchedEffect(feed.state) { refreshing = false }
        // Home always renders: Audius + listening history work even when Wave's own catalogue can't load.
        val failed = (feed.state as? Load.Failed)?.message
        val spConnected by app.spotify.connected.collectAsState()
        val spName = rememberLoad("sp-name", spConnected) { if (spConnected) runCatching { app.spotify.me().display_name }.getOrNull() else null }
        HomeContent(feed.value ?: HomeFeed(), me?.display_name ?: spName.value, bottomPadding, loaded = feed.value != null, catalogueError = failed)
    }
}

@Composable
private fun HomeContent(feed: HomeFeed, name: String?, bottomPadding: androidx.compose.ui.unit.Dp, loaded: Boolean, catalogueError: String?) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val playerState by app.player.state.collectAsState()
    var filter by rememberSaveable { mutableStateOf("All") }
    var showNotice by remember { mutableStateOf(false) }
    val play: (List<Track>, Int, String) -> Unit = { list, i, from -> app.player.play(list, i, from) }
    val show = { k: String -> filter == "All" || filter == k }

    val nothingYet = (loaded || catalogueError != null) && feed.recent.isEmpty() && feed.new_releases.isEmpty() && feed.playlists.isEmpty() && feed.featured_artists.isEmpty()
    var mode by rememberSaveable { mutableStateOf("Discover") }
    val historyVersion by app.session.historyVersion.collectAsState()
    val history = remember(historyVersion) { app.session.history() }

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
            Spacer(Modifier.height(14.dp))
        }

        item { SpotifyHomeSection() }
        item { Spacer(Modifier.height(8.dp)); QuickGrid(history) }
        item {
            Segmented(listOf("Discover", "Recent"), mode) { mode = it }
        }

        if (mode == "Recent") {
            if (history.isEmpty() && feed.recently_played.isEmpty()) item {
                EmptyState("Nothing played yet", "Songs you play in Wave show up here so you can jump back in. Your Spotify history is on Discover.")
            } else {
                item { SectionHeader("Jump back in") }
                item { TrackCarousel(history.take(12), "Jump back in") { l, i -> play(l, i, "Jump back in") } }
                item { SectionHeader("Recently played") }
                val recent = (history + feed.recently_played.filter { r -> history.none { it.id == r.id } }).take(30)
                items(recent.size) { i ->
                    val t = recent[i]
                    TrackRow(
                        t, onClick = { play(recent, i, "Recently played") }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        subtitle = t.artist_name + if (t.source == "audius") " · Audius" else "",
                        isCurrent = playerState.current?.id == t.id, isPlaying = playerState.isPlaying, onMore = { nav.trackActions(t) },
                    )
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
            return@LazyColumn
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
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
                Text(if (catalogueError != null) "Wave's catalogue is coming soon" else "Wave is just getting started", color = Wave.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    if (catalogueError != null) "Wave Musician uploads will appear here once Wave's website is live. Until then, play your Spotify music above."
                    else "No Wave Musicians have published yet. Until then, play your Spotify music above.",
                    color = Wave.Muted, style = MaterialTheme.typography.bodySmall,
                )
                if (app.account.me.value?.can_publish == true) TextButton(onClick = { nav.route("studio") }) { Text("Open Musician Studio", color = Wave.Electric) }
            }
        }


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
            Text(t.title, color = Wave.OnArt, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist_name, color = Wave.OnArt.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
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

// ── quick-access grid & segmented toggle ──────────────────────────────────
private data class Quick(val title: String, val art: String?, val seed: String, val liked: Boolean = false, val spotify: Boolean = false, val onClick: () -> Unit)

@Composable
private fun QuickGrid(history: List<Track>) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val me by app.account.me.collectAsState()
    val lib = rememberLoad("quick-lib", me?.id) { if (me != null) runCatching { app.api.library() }.getOrNull() else null }
    val spConnected by app.spotify.connected.collectAsState()
    val spLists = rememberLoad("quick-sp", spConnected) { if (spConnected) runCatching { app.spotify.myPlaylists(limit = 4).items.filterNotNull() }.getOrDefault(emptyList()) else emptyList() }
    val tiles = buildList {
        if (me != null) add(Quick("Liked Songs", null, "liked", liked = true) { nav.route("library") })
        lib.value?.playlists?.take(3)?.forEach { p -> add(Quick(p.name, p.artwork_url, p.id) { nav.playlist(p.id) }) }
        if (spConnected) {
            add(Quick("Spotify Liked Songs", null, "sp-liked", spotify = true) { nav.route("spotify/liked") })
            spLists.value?.take(3)?.forEach { p -> add(Quick(p.name, p.images?.firstOrNull()?.url, p.id, spotify = true) {
                p.uri?.let { u -> app.spotifyPlayer.play(listOf(SpTrack(uri = u)), 0, u) }
            }) }
        }
        history.distinctBy { it.artist_name }.take(4).forEach { t -> add(Quick(t.title, t.artwork_url, t.id) { app.player.play(listOf(t) + history.filter { it.id != t.id }.take(20), 0, "Jump back in") }) }
    }.take(8)
    if (tiles.isEmpty()) return
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { q -> QuickTile(q, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun QuickTile(q: Quick, modifier: Modifier) {
    Row(modifier.height(58.dp).glass(RoundedCornerShape(14.dp)).clickable(onClick = q.onClick), verticalAlignment = Alignment.CenterVertically) {
        if (q.spotify && q.art == null) {
            Box(Modifier.size(58.dp).background(Brush.linearGradient(listOf(Color(0xFF0E5A2E), Color(0xFF1ED760)))), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        } else if (q.liked) {
            Box(Modifier.size(58.dp).background(Brush.linearGradient(listOf(Wave.Electric, Wave.Electric))), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Favorite, null, tint = Wave.Ink, modifier = Modifier.size(24.dp))
            }
        } else {
            Artwork(q.art, q.seed, Modifier.size(58.dp), RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
        }
        Column(Modifier.padding(horizontal = 10.dp)) {
            Text(q.title, color = Wave.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = if (q.spotify) 1 else 2, overflow = TextOverflow.Ellipsis)
            if (q.spotify) Text("Spotify", color = Color(0xFF1ED760), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun Segmented(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp))
            .background(Wave.Glass).border(1.dp, Wave.GlassBorder, RoundedCornerShape(27.dp)).padding(5.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(22.dp))
                    .background(if (on) Brush.horizontalGradient(listOf(Wave.Electric, Wave.Electric)) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)))
                    .clickable { onSelect(o) },
                contentAlignment = Alignment.Center,
            ) { Text(o, color = if (on) Wave.Ink else Wave.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
        }
    }
}
