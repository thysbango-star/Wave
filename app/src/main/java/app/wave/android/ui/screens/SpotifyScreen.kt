package app.wave.android.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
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
import app.wave.android.data.SpImage
import app.wave.android.data.SpPlaylist
import app.wave.android.data.SpSearch
import app.wave.android.data.SpTrack
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.Chip
import app.wave.android.ui.components.EmptyState
import app.wave.android.ui.components.ExplicitTag
import app.wave.android.ui.components.LoadContent
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.PillButton
import app.wave.android.ui.components.SectionHeader
import app.wave.android.ui.components.WaveLoader
import app.wave.android.ui.components.glass
import app.wave.android.ui.components.openInTab
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.delay

private val SPOTIFY_GREEN = Color(0xFF1ED760)

/** Opens an item in the Spotify app (spotify: URI), falling back to open.spotify.com. */
fun openInSpotify(context: Context, uri: String?, url: String?) {
    val intents = listOfNotNull(uri?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)) }, url?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)) })
    for (i in intents) {
        if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)) return
    }
}

private fun List<SpImage>?.bestArt(): String? = this?.sortedBy { kotlin.math.abs((it.width ?: 300) - 300) }?.firstOrNull()?.url

/** "Listen on Spotify" attribution chip shown with Spotify content. */
@Composable
fun SpotifyBadge(modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(50)).background(SPOTIFY_GREEN.copy(alpha = .14f)).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(SPOTIFY_GREEN))
        Spacer(Modifier.width(5.dp))
        Text("Spotify", color = SPOTIFY_GREEN, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SpotifyRow(title: String, subtitle: String, art: String?, seed: String, explicit: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(art, seed, Modifier.size(56.dp), RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, color = Wave.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (explicit) { ExplicitTag(); Spacer(Modifier.width(4.dp)) }
                Text(subtitle, color = Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Icons.Rounded.OpenInNew, "Open in Spotify", tint = SPOTIFY_GREEN, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun SpotifyTrackItem(t: SpTrack) {
    val context = LocalContext.current
    SpotifyRow(
        t.name, t.artists.joinToString(", ") { it.name } + (t.album?.name?.let { " · $it" } ?: ""),
        t.album?.images.bestArt(), t.id ?: t.name, t.explicit,
    ) { openInSpotify(context, t.uri, t.external_urls.spotify) }
}

@Composable
fun SpotifyScreen(bottomPadding: Dp) {
    val app = WaveApp.instance
    val sp = app.spotify
    val nav = LocalNav.current
    val context = LocalContext.current
    val connected by sp.connected.collectAsState()

    Column(Modifier.fillMaxSize()) {
        ScreenTitleBar("Spotify", nav.back)
        when {
            !sp.isConfigured -> EmptyState(
                "Spotify isn't set up in this build",
                "Add SPOTIFY_CLIENT_ID (and optionally SPOTIFY_REDIRECT_URI) as GitHub secrets, then rebuild. See SPOTIFY.md in the repo.",
            )
            !connected -> ConnectCard { openInTab(context, sp.beginLogin().toString()) }
            else -> ConnectedSpotify(bottomPadding)
        }
    }
}

@Composable
private fun ConnectCard(onConnect: () -> Unit) {
    Column(Modifier.padding(20.dp).fillMaxWidth().glass(RoundedCornerShape(28.dp)).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(SPOTIFY_GREEN.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Link, null, tint = SPOTIFY_GREEN)
            }
            Spacer(Modifier.width(12.dp))
            Text("Connect Spotify", color = Wave.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Search Spotify and see your Liked Songs and playlists inside Wave. Anything you pick opens and plays in the Spotify app — Wave never plays or stores Spotify audio.",
            color = Wave.Muted, style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text("Wave asks to read your profile, Liked Songs and playlists. You can disconnect at any time.", color = Wave.Faint, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(20.dp))
        PillButton("Connect Spotify", onConnect, Modifier.fillMaxWidth())
    }
}

private val SP_TABS = listOf("Search", "Liked Songs", "Playlists")

@Composable
private fun ConnectedSpotify(bottomPadding: Dp) {
    val sp = WaveApp.instance.spotify
    var tab by rememberSaveable { mutableStateOf("Search") }
    var openPlaylist by remember { mutableStateOf<SpPlaylist?>(null) }
    val me = rememberLoad("sp-me") { sp.me() }

    Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(me.value?.images.bestArt(), me.value?.id ?: "me", Modifier.size(36.dp), CircleShape)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(me.value?.display_name ?: "Spotify account", color = Wave.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            SpotifyBadge()
        }
        TextButton(onClick = { sp.disconnect() }) { Text("Disconnect", color = Wave.Muted) }
    }
    Spacer(Modifier.height(10.dp))

    val pl = openPlaylist
    if (pl != null) {
        BackHandler { openPlaylist = null }
        PlaylistItems(pl, bottomPadding) { openPlaylist = null }
        return
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(SP_TABS) { t -> Chip(t, tab == t) { tab = t } }
    }
    Spacer(Modifier.height(8.dp))
    when (tab) {
        "Search" -> SpotifySearch(bottomPadding) { openPlaylist = it }
        "Liked Songs" -> LikedSongs(bottomPadding)
        else -> MyPlaylists(bottomPadding) { openPlaylist = it }
    }
}

@Composable
private fun SpotifySearch(bottomPadding: Dp, onPlaylist: (SpPlaylist) -> Unit) {
    val sp = WaveApp.instance.spotify
    val context = LocalContext.current
    var q by rememberSaveable { mutableStateOf("") }
    var res by remember { mutableStateOf<SpSearch?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(q) {
        if (q.isBlank()) { res = null; error = null; return@LaunchedEffect }
        delay(350)
        loading = true
        runCatching { sp.search(q.trim()) }.onSuccess { res = it; error = null }.onFailure { error = it.message }
        loading = false
    }
    Row(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(52.dp).glass(RoundedCornerShape(50), strong = true).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = Wave.Muted)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (q.isEmpty()) Text("Search Spotify", color = Wave.Faint, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                q, { q = it }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Wave.White),
                cursorBrush = SolidColor(Wave.Electric), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), modifier = Modifier.fillMaxWidth(),
            )
        }
        if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Rounded.Close, "Clear", tint = Wave.Muted) }
    }
    Spacer(Modifier.height(8.dp))
    val r = res
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        when {
            q.isBlank() -> item { EmptyState("Search all of Spotify", "Find any song, album or playlist. Results open in the Spotify app.") }
            loading && r == null -> item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { WaveLoader() } }
            error != null && r == null -> item { EmptyState("Spotify search failed", error ?: "") }
            r != null -> {
                val tracks = r.tracks?.items.orEmpty().filterNotNull()
                val albums = r.albums?.items.orEmpty().filterNotNull()
                val playlists = r.playlists?.items.orEmpty().filterNotNull()
                if (tracks.isEmpty() && albums.isEmpty() && playlists.isEmpty()) item { EmptyState("No Spotify results", "Try a different search.") }
                if (tracks.isNotEmpty()) { item { SectionHeader("Songs") }; items(tracks, key = { "t" + (it.id ?: it.name) }) { SpotifyTrackItem(it) } }
                if (albums.isNotEmpty()) {
                    item { SectionHeader("Albums") }
                    items(albums, key = { "a" + (it.id ?: it.name) }) { a ->
                        SpotifyRow(a.name, listOfNotNull(a.album_type?.replaceFirstChar { c -> c.uppercase() }, a.artists.joinToString(", ") { it.name }, a.release_date?.take(4)).joinToString(" · "),
                            a.images.bestArt(), a.id ?: a.name) { openInSpotify(context, a.uri, a.external_urls.spotify) }
                    }
                }
                if (playlists.isNotEmpty()) {
                    item { SectionHeader("Playlists") }
                    items(playlists, key = { "p" + it.id }) { p ->
                        SpotifyRow(p.name, "Playlist · ${p.owner?.display_name ?: "Spotify"}", p.images.bestArt(), p.id) { openInSpotify(context, p.uri, p.external_urls.spotify) }
                    }
                }
                item { Attribution() }
            }
        }
    }
}

@Composable
private fun LikedSongs(bottomPadding: Dp) {
    val sp = WaveApp.instance.spotify
    val page = rememberLoad("sp-liked") { sp.savedTracks() }
    LoadContent(page) { p ->
        val tracks = p.items.filterNotNull().mapNotNull { it.track }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            if (tracks.isEmpty()) item { EmptyState("No Liked Songs on Spotify", "Songs you like in Spotify appear here.") }
            else item { Text("${p.total} Liked Songs on Spotify", color = Wave.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
            items(tracks, key = { it.id ?: it.name }) { SpotifyTrackItem(it) }
            item { Attribution() }
        }
    }
}

@Composable
private fun MyPlaylists(bottomPadding: Dp, onOpen: (SpPlaylist) -> Unit) {
    val sp = WaveApp.instance.spotify
    val page = rememberLoad("sp-playlists") { sp.myPlaylists() }
    LoadContent(page) { p ->
        val lists = p.items.filterNotNull()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            if (lists.isEmpty()) item { EmptyState("No Spotify playlists", "Playlists you make or follow in Spotify appear here.") }
            items(lists, key = { it.id }) { pl ->
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(20.dp)).clickable { onOpen(pl) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(pl.images.bestArt(), pl.id, Modifier.size(56.dp), RoundedCornerShape(12.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(pl.name, color = Wave.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${pl.count} songs · ${pl.owner?.display_name ?: ""}", color = Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                }
            }
            item { Attribution() }
        }
    }
}

@Composable
private fun PlaylistItems(pl: SpPlaylist, bottomPadding: Dp, onBack: () -> Unit) {
    val sp = WaveApp.instance.spotify
    val context = LocalContext.current
    val page = rememberLoad("sp-pl-" + pl.id) { sp.playlistItems(pl.id) }
    Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("‹ Playlists", color = Wave.Muted) }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { openInSpotify(context, pl.uri, pl.external_urls.spotify) }) { Text("Open in Spotify", color = SPOTIFY_GREEN) }
    }
    Text(pl.name, color = Wave.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 20.dp))
    Spacer(Modifier.height(6.dp))
    LoadContent(page) { p ->
        val tracks = p.items.filterNotNull().mapNotNull { it.entry }.filter { it.type == null || it.type == "track" }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            if (tracks.isEmpty()) item {
                EmptyState("No songs to show", "Spotify only shares the songs inside playlists you own. Open it in Spotify to listen.", action = "Open in Spotify",
                    onAction = { openInSpotify(context, pl.uri, pl.external_urls.spotify) })
            }
            items(tracks.size) { i -> SpotifyTrackItem(tracks[i]) }
            item { Attribution() }
        }
    }
}

@Composable
private fun Attribution() {
    Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        SpotifyBadge()
        Spacer(Modifier.width(8.dp))
        Text("Content from Spotify · plays in the Spotify app", color = Wave.Faint, style = MaterialTheme.typography.labelSmall)
    }
}
