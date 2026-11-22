package app.wave.android.ui.screens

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wave.android.WaveApp
import app.wave.android.data.Track
import app.wave.android.player.PlayerState
import app.wave.android.ui.components.AlbumCarousel
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.EmptyState
import app.wave.android.ui.components.LoadContent
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.MusicianBadge
import app.wave.android.ui.components.PillButton
import app.wave.android.ui.components.PlaylistCarousel
import app.wave.android.ui.components.SectionHeader
import app.wave.android.ui.components.TrackCarousel
import app.wave.android.ui.components.TrackRow
import app.wave.android.ui.components.formatCount
import app.wave.android.ui.components.formatDuration
import app.wave.android.ui.components.formatTotal
import app.wave.android.ui.components.glass
import app.wave.android.ui.components.openExternal
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.components.share
import app.wave.android.ui.components.siteLink
import app.wave.android.ui.components.typeLabel
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.launch
import kotlinx.serialization.json.put

// ── shared header (artwork hero · title · actions · play) ─────────────────
@Composable
private fun HeroHeader(
    artworkUrl: String?,
    seed: String,
    title: String,
    meta: String,
    onPlay: (() -> Unit)?,
    circle: Boolean = false,
    badge: Boolean = false,
    actions: @Composable () -> Unit,
) {
    val nav = LocalNav.current
    val tint = rememberArtworkColor(artworkUrl)
    Box(Modifier.fillMaxWidth()) {
        if (circle) {
            Box(Modifier.fillMaxWidth().height(380.dp).background(Brush.verticalGradient(listOf(tint, Color.Transparent))))
            Artwork(artworkUrl, seed, Modifier.statusBarsPadding().padding(top = 56.dp).size(200.dp).align(Alignment.TopCenter), CircleShape)
        } else {
            Artwork(artworkUrl, seed, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f)
                    .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.25f), 0.45f to Color.Transparent, 1f to Wave.Forest900.copy(alpha = 0.95f))),
            )
        }
        IconButton(
            onClick = nav.back,
            modifier = Modifier.statusBarsPadding().padding(12.dp).size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f)),
        ) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Wave.White) }

        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp).padding(bottom = 4.dp)) {
            if (circle) Spacer(Modifier.height(270.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Wave.White, style = MaterialTheme.typography.displayMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
            if (badge) { Spacer(Modifier.height(6.dp)); MusicianBadge() }
            Spacer(Modifier.height(6.dp))
            Text(meta, color = Wave.Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { actions() }
                if (onPlay != null) {
                    Box(
                        Modifier.size(64.dp).clip(CircleShape).background(Wave.Electric).clickable(onClick = onPlay),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.PlayArrow, "Play", tint = Wave.Ink, modifier = Modifier.size(36.dp)) }
                }
            }
        }
    }
}

@Composable
private fun HeaderAction(icon: ImageVector, label: String, tint: Color = Wave.White, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, label, tint = tint, modifier = Modifier.size(26.dp)) }
}

private fun LazyListScope.trackList(tracks: List<Track>, state: PlayerState, from: String, numbered: Boolean = false, trailing: (@Composable (Int, Track) -> Unit)? = null) {
    items(tracks.size) { i ->
        val t = tracks[i]
        val nav = LocalNav.current
        val rowTrailing: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? =
            if (trailing != null) ({ trailing(i, t) }) else null
        TrackRow(
            t,
            onClick = { WaveApp.instance.player.play(tracks, i, from) },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            isCurrent = state.current?.id == t.id,
            isPlaying = state.isPlaying,
            number = if (numbered) i + 1 else null,
            subtitle = if (numbered) "${t.artist_name} · ${formatDuration(t.duration_sec)}" else null,
            onMore = { nav.trackActions(t) },
            trailing = rowTrailing,
        )
    }
}

// ── album ──────────────────────────────────────────────────────────────────
@Composable
fun AlbumScreen(id: String, bottomPadding: Dp) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val context = LocalContext.current
    val state by app.player.state.collectAsState()
    val page = rememberLoad(id) { app.api.album(id) }
    var saved by remember(page.value) { mutableStateOf(page.value?.album?.saved ?: false) }
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf(false) }

    LoadContent(page) { p ->
        val a = p.album
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            item {
                HeroHeader(
                    a.artwork_url, a.id, a.title,
                    "${typeLabel(a.type)} · ${a.artist_name} · ${a.release_date?.take(4) ?: ""} · ${p.tracks.size} songs, ${formatTotal(p.total_duration_sec)}",
                    onPlay = if (p.tracks.isNotEmpty()) ({ app.player.play(p.tracks, 0, a.title) }) else null,
                ) {
                    HeaderAction(Icons.Rounded.Shuffle, "Shuffle") { app.player.playShuffled(p.tracks, a.title) }
                    HeaderAction(if (saved) Icons.Rounded.LibraryAddCheck else Icons.Rounded.LibraryAdd, if (saved) "Saved" else "Save", if (saved) Wave.Electric else Wave.White) {
                        if (!app.account.signedIn) nav.signIn() else scope.launch {
                            runCatching { app.api.toggleSaveAlbum(a.id) }.onSuccess { saved = it.saved; app.account.changed() }
                        }
                    }
                    HeaderAction(Icons.Rounded.Share, "Share") { share(context, "${a.title} — ${a.artist_name}", siteLink("Album", a.id)) }
                    a.spotify_url?.let { HeaderAction(Icons.Rounded.OpenInNew, "Open in Spotify") { openExternal(context, it) } }
                    if (!a.is_owner) HeaderAction(Icons.Rounded.Flag, "Report", Wave.Muted) { report = true }
                }
            }
            item {
                Text(
                    a.artist_name, color = Wave.White, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).clickable { nav.artist(a.artist_id) },
                )
                if (a.description.isNotBlank()) Text(a.description, color = Wave.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            }
            if (p.tracks.isEmpty()) item { EmptyState("No songs yet", "This release doesn't have any public songs yet.") }
            trackList(p.tracks, state, a.title, numbered = true)
        }
    }
    if (report) page.value?.let { ReportDialog("album", it.album.id, it.album.title) { report = false } }
}

// ── playlist ───────────────────────────────────────────────────────────────
@Composable
fun PlaylistScreen(id: String, bottomPadding: Dp) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val context = LocalContext.current
    val state by app.player.state.collectAsState()
    val version by app.account.version.collectAsState()
    val page = rememberLoad(id, version) { app.api.playlist(id) }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var reorder by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    var order by remember(page.value) { mutableStateOf(page.value?.tracks ?: emptyList()) }

    LoadContent(page) { p ->
        val pl = p.playlist
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            item {
                HeroHeader(
                    pl.artwork_url ?: p.tracks.firstOrNull()?.artwork_url, pl.id, pl.name,
                    "${pl.owner_name} · ${if (pl.visibility == "public") "Public" else "Private"} · ${p.tracks.size} songs, ${formatTotal(p.total_duration_sec)}",
                    onPlay = if (p.tracks.isNotEmpty()) ({ app.player.play(p.tracks, 0, pl.name) }) else null,
                ) {
                    HeaderAction(Icons.Rounded.Shuffle, "Shuffle") { app.player.playShuffled(p.tracks, pl.name) }
                    if (pl.visibility == "public") HeaderAction(Icons.Rounded.Share, "Share") { share(context, pl.name, siteLink("Playlist", pl.id)) }
                    if (pl.is_owner) {
                        HeaderAction(Icons.Rounded.Edit, "Edit") { editing = true }
                        HeaderAction(if (reorder) Icons.Rounded.Check else Icons.Rounded.ArrowDownward, if (reorder) "Done" else "Reorder", if (reorder) Wave.Electric else Wave.White) {
                            if (reorder) scope.launch {
                                runCatching { app.api.updatePlaylist(pl.id) { put("track_ids", app.api.stringArray(order.map { it.id })) } }
                                app.account.changed()
                            }
                            reorder = !reorder
                        }
                        HeaderAction(Icons.Rounded.Delete, "Delete", Wave.Muted) { confirmDelete = true }
                    } else {
                        HeaderAction(Icons.Rounded.Flag, "Report", Wave.Muted) { report = true }
                    }
                }
            }
            if (pl.description.isNotBlank()) item { Text(pl.description, color = Wave.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
            if (p.tracks.isEmpty()) item {
                EmptyState("This playlist is empty", if (pl.is_owner) "Add songs from any track's menu." else "Nothing here yet.", action = if (pl.is_owner) "Find music" else null, onAction = { nav.route("search") })
            }
            val list = if (reorder) order else p.tracks
            val ownerTrailing: (@Composable (Int, Track) -> Unit)? = if (!pl.is_owner) null else ({ i, t ->
                if (reorder) {
                    IconButton(onClick = { if (i > 0) order = order.toMutableList().apply { add(i - 1, removeAt(i)) } }) { Icon(Icons.Rounded.ArrowUpward, "Move up", tint = Wave.White) }
                    IconButton(onClick = { if (i < order.size - 1) order = order.toMutableList().apply { add(i + 1, removeAt(i)) } }) { Icon(Icons.Rounded.ArrowDownward, "Move down", tint = Wave.White) }
                } else {
                    IconButton(onClick = {
                        scope.launch { runCatching { app.api.removeFromPlaylist(pl.id, t.id) }; app.account.changed() }
                    }) { Icon(Icons.Rounded.Remove, "Remove", tint = Wave.Muted) }
                }
            })
            trackList(list, state, pl.name, trailing = ownerTrailing)
        }
        if (editing) EditPlaylistDialog(pl.id, pl.name, pl.description, pl.visibility == "public") { editing = false }
        if (confirmDelete) AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Wave.Forest900,
            title = { Text("Delete “${pl.name}”?", color = Wave.White) },
            text = { Text("This can't be undone.", color = Wave.Muted) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { runCatching { app.api.deletePlaylist(pl.id) }.onSuccess { app.account.changed(); nav.back() } }
                }) { Text("Delete", color = Wave.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = Wave.Muted) } },
        )
        if (report) ReportDialog("playlist", pl.id, pl.name) { report = false }
    }
}

@Composable
private fun EditPlaylistDialog(id: String, name0: String, desc0: String, public0: Boolean, onDismiss: () -> Unit) {
    val app = WaveApp.instance
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(name0) }
    var desc by remember { mutableStateOf(desc0) }
    var public by remember { mutableStateOf(public0) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Wave.Forest900,
        title = { Text("Edit playlist", color = Wave.White) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Public", color = Wave.White)
                        Text("Private songs inside stay private to their owner.", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(public, { public = it }, colors = SwitchDefaults.colors(checkedTrackColor = Wave.Electric, checkedThumbColor = Wave.Ink))
                }
                error?.let { Text(it, color = Wave.Danger) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                scope.launch {
                    runCatching {
                        app.api.updatePlaylist(id) { put("name", name); put("description", desc); put("visibility", if (public) "public" else "private") }
                    }.onSuccess { app.account.changed(); onDismiss() }.onFailure { error = it.message }
                }
            }) { Text("Save", color = Wave.Electric) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Wave.Muted) } },
    )
}

// ── artist ─────────────────────────────────────────────────────────────────
@Composable
fun ArtistScreen(id: String, bottomPadding: Dp) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val context = LocalContext.current
    val state by app.player.state.collectAsState()
    val page = rememberLoad(id) { app.api.artist(id) }
    val scope = rememberCoroutineScope()
    var followed by remember(page.value) { mutableStateOf(page.value?.artist?.followed ?: false) }
    var followers by remember(page.value) { mutableStateOf(page.value?.artist?.follower_count ?: 0L) }
    var report by remember { mutableStateOf(false) }

    LoadContent(page) { p ->
        val a = p.artist
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            item {
                Box(Modifier.fillMaxWidth()) {
                    Artwork(a.banner_url ?: a.avatar_url, a.id + "banner", Modifier.fillMaxWidth().height(300.dp), RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
                    Box(Modifier.fillMaxWidth().height(300.dp).background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.3f), 0.5f to Color.Transparent, 1f to Wave.Forest900)))
                    IconButton(onClick = nav.back, modifier = Modifier.statusBarsPadding().padding(12.dp).size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f))) {
                        Icon(Icons.Rounded.ArrowBack, "Back", tint = Wave.White)
                    }
                    Artwork(
                        a.avatar_url, a.id, Modifier.padding(start = 20.dp).offset(y = 250.dp).size(104.dp).border(3.dp, Wave.Forest900, CircleShape), CircleShape,
                        icon = Icons.Rounded.Person,
                    )
                }
                Spacer(Modifier.height(62.dp))
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text(a.display_name, color = Wave.White, style = MaterialTheme.typography.displayMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (a.is_musician) { MusicianBadge(); Spacer(Modifier.width(8.dp)) }
                        Text("@${a.username}", color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${formatCount(followers)} followers · ${formatCount(a.following_count)} following" + (if (a.is_musician) " · ${formatCount(p.total_plays)} plays" else "") + (a.genre?.let { " · $it" } ?: ""),
                        color = Wave.Muted, style = MaterialTheme.typography.bodyMedium,
                    )
                    if (a.bio.isNotBlank()) { Spacer(Modifier.height(10.dp)); Text(a.bio, color = Wave.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium) }
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (a.is_self) {
                            PillButton("Edit profile", { nav.route("editprofile") }, primary = false)
                        } else {
                            PillButton(if (followed) "Following" else "Follow", {
                                if (!app.account.signedIn) nav.signIn() else scope.launch {
                                    runCatching { app.api.toggleFollow(a.id) }.onSuccess { followed = it.followed; followers = it.follower_count; app.account.changed() }
                                }
                            }, primary = !followed)
                        }
                        if (p.tracks.isNotEmpty()) PillButton("Play", { app.player.play(p.popular.ifEmpty { p.tracks }, 0, a.display_name) }, icon = Icons.Rounded.PlayArrow, primary = false)
                        IconButton(onClick = { share(context, a.display_name, siteLink("Artist", a.id)) }, modifier = Modifier.glass(CircleShape)) { Icon(Icons.Rounded.Share, "Share", tint = Wave.White) }
                        if (!a.is_self) IconButton(onClick = { report = true }) { Icon(Icons.Rounded.Flag, "Report", tint = Wave.Muted) }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (p.popular.isNotEmpty()) {
                item { SectionHeader("Popular") }
                trackList(p.popular, state, a.display_name, numbered = true)
            }
            if (p.releases.isNotEmpty()) { item { SectionHeader("Releases") }; item { AlbumCarousel(p.releases) } }
            if (p.playlists.isNotEmpty()) { item { SectionHeader("Playlists") }; item { PlaylistCarousel(p.playlists) } }
            if (p.favourites.isNotEmpty()) {
                item { SectionHeader("Favourites") }
                item { TrackCarousel(p.favourites, "Favourites") { l, i -> app.player.play(l, i, "${a.display_name}'s favourites") } }
            }
            if (a.is_musician && p.tracks.isEmpty()) item { EmptyState("No public releases yet", "When ${a.display_name} publishes music it'll appear here.") }
        }
    }
    if (report) page.value?.let { ReportDialog("artist", it.artist.id, it.artist.display_name) { report = false } }
}

// ── track ──────────────────────────────────────────────────────────────────
@Composable
fun TrackScreen(id: String, bottomPadding: Dp) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val context = LocalContext.current
    val state by app.player.state.collectAsState()
    val page = rememberLoad(id) { app.api.track(id) }
    var track by remember(page.value) { mutableStateOf(page.value?.track) }
    var addTo by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }

    LoadContent(page) { p ->
        val t = track ?: p.track
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            item {
                HeroHeader(
                    t.artwork_url, t.id, t.title,
                    listOfNotNull(t.artist_name, t.album_title, t.genre, t.release_date?.take(4), formatDuration(t.duration_sec)).joinToString(" · "),
                    onPlay = { app.player.play(listOf(t) + p.more_by_artist, 0, t.title) },
                ) {
                    HeaderAction(if (t.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like", if (t.liked) Wave.Electric else Wave.White) {
                        if (!app.account.signedIn) nav.signIn() else app.account.toggleLike(t) { track = it }
                    }
                    HeaderAction(Icons.Rounded.PlaylistAdd, "Add to playlist") { if (!app.account.signedIn) nav.signIn() else addTo = true }
                    HeaderAction(Icons.Rounded.Share, "Share") { share(context, "${t.title} — ${t.artist_name}", siteLink("Track", t.id)) }
                    if (!t.is_owner) HeaderAction(Icons.Rounded.Flag, "Report", Wave.Muted) { report = true }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    if (t.explicit) Text("Explicit", color = Wave.Muted, style = MaterialTheme.typography.labelMedium)
                    Text("${formatCount(t.play_count)} plays · ${formatCount(t.like_count)} likes", color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
                    p.artist?.let { a ->
                        Spacer(Modifier.height(14.dp))
                        Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).clickable { nav.artist(a.id) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Artwork(a.avatar_url, a.id, Modifier.size(52.dp), CircleShape)
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(a.display_name, color = Wave.White, style = MaterialTheme.typography.titleMedium)
                                Text("${formatCount(a.follower_count)} followers", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            if (a.is_musician) MusicianBadge(compact = true)
                        }
                    }
                    p.album?.let { al ->
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).clickable { nav.album(al.id) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Artwork(al.artwork_url, al.id, Modifier.size(52.dp), RoundedCornerShape(14.dp))
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(al.title, color = Wave.White, style = MaterialTheme.typography.titleMedium)
                                Text("${typeLabel(al.type)} · ${al.track_count} songs", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (t.description.isNotBlank()) { Spacer(Modifier.height(14.dp)); Text(t.description, color = Wave.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium) }
                    t.spotify_url?.let { url ->
                        Spacer(Modifier.height(14.dp))
                        // Link-out only: Spotify audio is never played or stored by Wave.
                        PillButton("Also on Spotify — open in Spotify", { openExternal(context, url) }, primary = false, icon = Icons.Rounded.OpenInNew)
                    }
                    if (t.lyrics.isNotBlank()) {
                        Spacer(Modifier.height(18.dp))
                        Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp)).padding(20.dp)) {
                            Text("Lyrics", color = Wave.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(10.dp))
                            Text(t.lyrics, color = Wave.White.copy(alpha = 0.9f), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            if (p.more_by_artist.isNotEmpty()) {
                item { SectionHeader("More by ${t.artist_name}") }
                trackList(p.more_by_artist, state, t.artist_name)
            }
        }
        if (addTo) AddToPlaylistSheet(t) { addTo = false }
        if (report) ReportDialog("track", t.id, t.title) { report = false }
    }
}

// ── genre ──────────────────────────────────────────────────────────────────
@Composable
fun GenreScreen(genre: String, bottomPadding: Dp) {
    val app = WaveApp.instance
    val state by app.player.state.collectAsState()
    val page = rememberLoad(genre) { app.api.genre(genre) }
    LoadContent(page) { p ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            item {
                HeroHeader(null, genre, genre, "${p.tracks.size} songs on Wave", onPlay = if (p.tracks.isNotEmpty()) ({ app.player.play(p.tracks, 0, genre) }) else null) {
                    HeaderAction(Icons.Rounded.Shuffle, "Shuffle") { app.player.playShuffled(p.tracks, genre) }
                }
            }
            if (p.albums.isNotEmpty()) { item { SectionHeader("Releases") }; item { AlbumCarousel(p.albums) } }
            if (p.tracks.isNotEmpty()) item { SectionHeader("Songs") }
            if (p.tracks.isEmpty()) item { EmptyState("Nothing in $genre yet", "Be the first to publish in this genre.") }
            trackList(p.tracks, state, genre)
        }
    }
}
