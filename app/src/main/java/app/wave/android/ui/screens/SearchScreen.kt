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
import app.wave.android.data.Audius
import app.wave.android.data.Audius.toWave
import app.wave.android.data.SearchResults
import app.wave.android.data.SpTrack
import app.wave.android.data.Track
import app.wave.android.ui.components.AlbumCarousel
import app.wave.android.ui.components.ArtistCarousel
import app.wave.android.ui.components.Chip
import app.wave.android.ui.components.EmptyState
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
    // Browse tiles: one real cover per genre from Audius' trending songs
    val browseArt = rememberLoad("browse-art") {
        val all = runCatching { Audius.trending() }.getOrDefault(emptyList())
        val map = all.groupBy { (it.genre ?: "").lowercase() }.mapValues { (_, v) -> v.first().artwork?.medium }.toMutableMap()
        // fill genres missing from the overall chart, one light request each (well inside Audius' rate limit)
        for (g in Audius.GENRES) if (map[g.lowercase()] == null) {
            runCatching { Audius.trending(g).firstOrNull()?.artwork?.medium }.getOrNull()?.let { map[g.lowercase()] = it }
        }
        map.toMap()
    }.value.orEmpty()
    val historyVersion by app.session.historyVersion.collectAsState()
    val favGenres = remember(historyVersion) {
        app.session.history().mapNotNull { it.genre?.takeIf { g -> g.isNotBlank() } }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.take(6).map { it.key }
    }
    val openGenre: (String) -> Unit = { g -> if (Audius.GENRES.any { it.equals(g, true) }) nav.route("audius/" + android.net.Uri.encode(g)) else nav.genre(g) }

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

    // Free, full-length independent music from Audius alongside Wave's catalogue
    var audius by remember { mutableStateOf<List<Track>>(emptyList()) }
    LaunchedEffect(query, tab) {
        val q = query.trim()
        if (q.isEmpty() || (tab != "all" && tab != "tracks")) { audius = emptyList(); return@LaunchedEffect }
        delay(320)
        audius = runCatching { Audius.searchTracks(q).take(8).map { it.toWave() } }.getOrDefault(emptyList())
    }

    // Spotify (link-out) results when the user has connected Spotify
    val spConnected by app.spotify.connected.collectAsState()
    var spotifyTracks by remember { mutableStateOf<List<SpTrack>>(emptyList()) }
    LaunchedEffect(query, tab, spConnected) {
        val q = query.trim()
        if (!spConnected || q.isEmpty() || (tab != "all" && tab != "tracks")) { spotifyTracks = emptyList(); return@LaunchedEffect }
        delay(380)
        spotifyTracks = runCatching { app.spotify.search(q, types = "track", limit = 5).tracks?.items.orEmpty().filterNotNull() }.getOrDefault(emptyList())
    }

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
                    if (query.isEmpty()) Text("Songs, artists, albums, genres", color = Wave.Faint, style = MaterialTheme.typography.bodyLarge)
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
            item { SectionHeader("Browse all") }
            val tiles = genres.value.orEmpty().map { it to true } + Audius.GENRES.map { it to false }
            items(tiles.chunked(2).size) { r ->
                val row = tiles.chunked(2)[r]
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (g, wave) ->
                        val idx = tiles.indexOfFirst { it.first == g }
                        BrowseTile(g, browseArt[g.lowercase()], BROWSE_COLORS[idx % BROWSE_COLORS.size], if (wave) "On Wave" else null, Modifier.weight(1f)) {
                            if (wave) nav.genre(g) else nav.route("audius/" + android.net.Uri.encode(g))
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

        val r = results
        when {
            loading && r == null -> item { Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { WaveLoader() } }
            error != null && r == null -> item { EmptyState("Search is unavailable", error ?: "") }
            r == null -> {}
            r.isEmpty -> item { EmptyState("No results for “${query.trim()}”", "Check the spelling, or try an artist, song or genre.") }
            else -> {
                if (loading) item { Box(Modifier.fillMaxWidth().padding(4.dp), contentAlignment = Alignment.Center) { WaveLoader(Modifier.size(20.dp)) } }
                if (r.tracks.isNotEmpty()) {
                    item { SectionHeader("Songs") }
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
        if (audius.isNotEmpty()) {
            item { SectionHeader("From Audius", action = "More", onAction = { nav.route("audius") }) }
            items(audius.size) { i ->
                val t = audius[i]
                TrackRow(
                    t, onClick = { commit(query); app.player.play(audius, i, "Audius · ${query.trim()}") },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    isCurrent = playerState.current?.id == t.id, isPlaying = playerState.isPlaying,
                    onMore = { nav.trackActions(t) },
                )
            }
            item { AudiusCredit() }
        }
        if (spotifyTracks.isNotEmpty()) {
            item { SectionHeader("From Spotify", action = "More", onAction = { nav.route("spotify") }) }
            items(spotifyTracks.size) { i -> SpotifyTrackItem(spotifyTracks[i]) }
            item { Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) { SpotifyBadge() } }
        }
    }
}

private val BROWSE_COLORS = listOf(
    Color(0xFF1E7A4F), Color(0xFF8A2D5C), Color(0xFF0E6E74), Color(0xFFB4532A), Color(0xFF3B4FA8), Color(0xFF6B3FA0),
    Color(0xFF9A7A16), Color(0xFF2F6B3B), Color(0xFFA23B3B), Color(0xFF136F63), Color(0xFF7A4A8C), Color(0xFF4C6A1F),
)

/** Colourful browse card: title top-left, a real cover tilted into the bottom-right corner. */
@Composable
private fun BrowseTile(title: String, art: String?, color: Color, tag: String?, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(108.dp).clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(color, color.copy(alpha = .78f)))).clickable(onClick = onClick)) {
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
