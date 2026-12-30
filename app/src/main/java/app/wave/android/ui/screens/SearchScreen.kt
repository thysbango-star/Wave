package app.wave.android.ui.screens

import androidx.compose.foundation.clickable
import app.wave.android.ui.components.Artwork
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wave.android.WaveApp
import app.wave.android.data.SpSearch
import app.wave.android.data.SearchResults
import app.wave.android.data.SpTrack
import app.wave.android.data.Track
import app.wave.android.ui.components.AlbumCarousel
import app.wave.android.ui.components.ArtistCarousel
import app.wave.android.ui.components.Chip
import app.wave.android.ui.components.EmptyState
import app.wave.android.ui.components.MediaCard
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.PlaylistCarousel
import app.wave.android.ui.components.SectionHeader
import app.wave.android.ui.components.TrackRow
import app.wave.android.ui.components.WaveLoader
import app.wave.android.ui.components.glass
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.delay

private val TABS = listOf("all" to "All", "tracks" to "Songs", "artists" to "Artists", "albums" to "Albums", "playlists" to "Playlists", "genres" to "Genres")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(bottomPadding: Dp) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val focus = LocalFocusManager.current
    val playerState by app.player.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf("all") }
    var results by remember { mutableStateOf<SearchResults?>(null) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var recent by remember { mutableStateOf(app.session.recentSearches()) }
    val genres = rememberLoad("genres") { app.api.home().genres }
    val focusRequester = remember { FocusRequester() }
    val historyVersion by app.session.historyVersion.collectAsState()
    val favGenres = remember(historyVersion) {
        app.session.history().mapNotNull { it.genre?.takeIf { g -> g.isNotBlank() } }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.take(6).map { it.key }
    }
    val openGenre: (String) -> Unit = { g -> query = g }

    LaunchedEffect(query, tab) {
        val q = query.trim()
        if (q.isEmpty()) { results = null; suggestions = emptyList(); loading = false; return@LaunchedEffect }
        delay(280) // debounce
        loading = true
        error = null
        runCatching { app.api.suggest(q) }.onSuccess { suggestions = it.filter { s -> !s.equals(q, true) } }
        runCatching { app.api.search(q, tab) }
            .onSuccess { results = it }
            .onFailure { error = it.message }
        loading = false
    }

    // Spotify comes first: songs, albums and playlists, all playable in Wave.
    val spConnected by app.spotify.connected.collectAsState()
    var spRes by remember { mutableStateOf<SpSearch?>(null) }
    var spLoading by remember { mutableStateOf(false) }
    LaunchedEffect(query, spConnected) {
        val q = query.trim()
        if (!spConnected || q.isEmpty()) { spRes = null; spLoading = false; return@LaunchedEffect }
        delay(300)
        spLoading = true
        spRes = runCatching { app.spotify.search(q, types = "track,album,playlist", limit = 10) }.getOrNull()
        spLoading = false
    }
    val spTracks = spRes?.tracks?.items.orEmpty().filterNotNull()
    val spAlbums = spRes?.albums?.items.orEmpty().filterNotNull()
    val spLists = spRes?.playlists?.items.orEmpty().filterNotNull()

    fun commit(q: String) {
        if (q.isBlank()) return
        app.session.pushRecentSearch(q)
        recent = app.session.recentSearches()
        focus.clearFocus()
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        item {
            Text("Search", color = Wave.White, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.statusBarsPadding().padding(start = 20.dp, top = 16.dp, bottom = 12.dp))
            Row(
                Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(54.dp).glass(RoundedCornerShape(50), strong = true).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = Wave.Muted)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(if (spConnected) "Search Spotify and Wave" else "Songs, artists, albums, genres", color = Wave.Faint, style = MaterialTheme.typography.bodyLarge)
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Wave.White),
                        cursorBrush = SolidColor(Wave.Electric),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { commit(query) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                }
                if (query.isNotEmpty()) IconButton(onClick = { query = ""; results = null }) { Icon(Icons.Rounded.Close, "Clear search", tint = Wave.Muted) }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (query.isBlank()) {
            if (recent.isNotEmpty()) {
                item { SectionHeader("Recent searches", action = "Clear", onAction = { app.session.clearRecentSearches(); recent = emptyList() }) }
                items(recent) { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable { query = r }.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.History, null, tint = Wave.Muted, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(r, color = Wave.White, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.NorthWest, null, tint = Wave.Faint, modifier = Modifier.size(18.dp))
                    }
                }
            }
            // favourite genres from what you've been playing
            val fav = favGenres
            if (fav.isNotEmpty()) {
                item { SectionHeader("Your favourite genres") }
                item {
                    FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        fav.forEach { g -> Chip(g, false) { openGenre(g) } }
                    }
                }
            }
            if (!spConnected && app.spotify.isConfigured) item { SpotifyHomeSection() }
            item { SectionHeader("Browse all") }
            val tiles = genres.value.orEmpty().map { it to true } + SPOTIFY_GENRES.map { it to false }
            items(tiles.chunked(2).size) { r ->
                val row = tiles.chunked(2)[r]
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (g, wave) ->
                        val idx = tiles.indexOfFirst { it.first == g }
                        BrowseTile(g, null, BROWSE_COLORS[idx % BROWSE_COLORS.size], if (wave) "On Wave" else null, Modifier.weight(1f)) {
                            if (wave) nav.genre(g) else { query = g }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            return@LazyColumn
        }

        if (suggestions.isNotEmpty()) item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(suggestions) { s ->
                    Row(
                        Modifier.glass(RoundedCornerShape(50)).clickable { query = s; commit(s) }.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Search, null, tint = Wave.Muted, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s, color = Wave.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TABS) { (k, v) -> Chip(v, tab == k) { tab = k } }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (spConnected) {
            if (spLoading && spRes == null) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { WaveLoader() } }
            if (spTracks.isNotEmpty() && (tab == "all" || tab == "tracks")) {
                item { SectionHeader("Songs on Spotify") }
                items(spTracks.size) { i -> SpotifyTrackItem(spTracks[i], spTracks, i) }
            }
            if (spAlbums.isNotEmpty() && (tab == "all" || tab == "albums")) {
                item { SectionHeader("Albums on Spotify") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(spAlbums.size) { i ->
                            val al = spAlbums[i]
                            MediaCard(al.name, al.artists.joinToString(", ") { it.name }, al.images.firstOrNull()?.url, al.id ?: al.name, onClick = {
                                al.uri?.let { u -> app.spotifyPlayer.play(listOf(SpTrack(uri = u)), 0, u) }
                            })
                        }
                    }
                }
            }
            if (spLists.isNotEmpty() && (tab == "all" || tab == "playlists")) {
                item { SectionHeader("Playlists on Spotify") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(spLists.size) { i ->
                            val pl = spLists[i]
                            MediaCard(pl.name, pl.owner?.display_name ?: "Spotify", pl.images?.firstOrNull()?.url, pl.id, onClick = {
                                pl.uri?.let { u -> app.spotifyPlayer.play(listOf(SpTrack(uri = u)), 0, u) }
                            })
                        }
                    }
                }
            }
            if (spRes != null) item { Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) { SpotifyBadge() } }
        } else if (app.spotify.isConfigured) item { SpotifyHomeSection() }

        val r = results
        val hasSpotify = spTracks.isNotEmpty() || spAlbums.isNotEmpty() || spLists.isNotEmpty()
        when {
            loading && r == null -> item { Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { WaveLoader() } }
            error != null && r == null -> if (!hasSpotify && !spLoading) item { EmptyState("Search is unavailable", error ?: "") }
            r == null -> {}
            r.isEmpty -> if (!hasSpotify && !spLoading) item { EmptyState("No results for “${query.trim()}”", "Check the spelling, or try an artist, song or genre.") }
            else -> {
                if (loading) item { Box(Modifier.fillMaxWidth().padding(4.dp), contentAlignment = Alignment.Center) { WaveLoader(Modifier.size(20.dp)) } }
                if (r.tracks.isNotEmpty()) {
                    item { SectionHeader("Songs on Wave") }
                    items(r.tracks.size) { i ->
                        val t = r.tracks[i]
                        TrackRow(
                            t, onClick = { commit(query); app.player.play(r.tracks, i, "Search · ${query.trim()}") },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            isCurrent = playerState.current?.id == t.id, isPlaying = playerState.isPlaying,
                            onMore = { nav.trackActions(t) },
                        )
                    }
                }
                if (r.artists.isNotEmpty()) { item { SectionHeader("Artists") }; item { ArtistCarousel(r.artists) } }
                if (r.albums.isNotEmpty()) { item { SectionHeader("Albums") }; item { AlbumCarousel(r.albums) } }
                if (r.playlists.isNotEmpty()) { item { SectionHeader("Playlists") }; item { PlaylistCarousel(r.playlists) } }
                if (r.genres.isNotEmpty()) {
                    item { SectionHeader("Genres") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(r.genres) { g -> GenreTile(g) { nav.genre(g) } }
                        }
                    }
                }
            }
        }
    }
}

private val BROWSE_COLORS = listOf(
    Color(0xFF1F4BFF), Color(0xFF0B1A4A), Color(0xFF3F6BFF), Color(0xFF1236D6), Color(0xFF16214F), Color(0xFF2B59FF),
    Color(0xFF0E2C8C), Color(0xFF4C7BFF), Color(0xFF1A2F7A), Color(0xFF2747C8), Color(0xFF0B0D14), Color(0xFF3355E8),
)

/** Colourful browse card: title top-left, a real cover tilted into the bottom-right corner. */
@Composable
private fun BrowseTile(title: String, art: String?, color: Color, tag: String?, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(108.dp).clip(RoundedCornerShape(22.dp)).background(color).clickable(onClick = onClick)) {
        Column(Modifier.padding(14.dp).fillMaxWidth(.62f)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (tag != null) Text(tag, color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.labelSmall)
        }
        Artwork(
            art, title,
            Modifier.align(Alignment.BottomEnd).offset(x = 14.dp, y = 10.dp).size(78.dp)
                .graphicsLayer { rotationZ = 22f }.shadow(10.dp, RoundedCornerShape(10.dp)),
            RoundedCornerShape(10.dp),
        )
    }
}

private val SPOTIFY_GENRES = listOf("Pop", "Hip-Hop", "R&B", "Amapiano", "Afrobeats", "Dance", "Electronic", "Rock", "Indie", "Lo-Fi", "Jazz", "Gospel")
