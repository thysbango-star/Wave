package app.wave.android.ui.screens

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PhoneAndroid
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.wave.android.WaveApp
import app.wave.android.data.Track
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.Chip
import app.wave.android.ui.components.EmptyState
import app.wave.android.ui.components.Load
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.MusicianBadge
import app.wave.android.ui.components.SectionHeader
import app.wave.android.ui.components.TrackRow
import app.wave.android.ui.components.WaveLoader
import app.wave.android.ui.components.glass
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.components.typeLabel
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val LIB_TABS = listOf("Playlists", "Liked", "Albums", "Artists", "Recent", "On this device", "Audius")

@Composable
fun LibraryScreen(bottomPadding: Dp) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val me by app.account.me.collectAsState()
    val version by app.account.version.collectAsState()
    val state by app.player.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf("Playlists") }
    var creating by remember { mutableStateOf(false) }
    val signedIn = me != null
    val lib = rememberLoad(version, me?.id) { if (app.account.signedIn) app.api.library() else null }
    // Playlists on this phone: they work with or without a Wave account.
    var openLocal by rememberSaveable { mutableStateOf<String?>(null) }
    var creatingLocal by remember { mutableStateOf(false) }
    openLocal?.let { id -> LocalPlaylistScreen(id, bottomPadding) { openLocal = null }; return }
    if (creatingLocal) NewLocalPlaylistDialog(null, onDismiss = { creatingLocal = false }) { openLocal = it }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        item {
            Row(Modifier.statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Your Library", color = Wave.White, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { if (signedIn) creating = true else creatingLocal = true }, modifier = Modifier.glass(CircleShape)) { Icon(Icons.Rounded.Add, "New playlist", tint = Wave.White) }
            }
            Spacer(Modifier.height(12.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LIB_TABS + if (app.spotify.isConfigured) listOf("Spotify") else emptyList()) { t ->
                    Chip(t, tab == t) { when (t) { "Spotify" -> nav.route("spotify"); "Audius" -> nav.route("audius"); else -> tab = t } }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (tab == "On this device") {
            item { DeviceMusic() }
            return@LazyColumn
        }
        if (!signedIn && !app.api.isConfigured) {
            // No Wave account yet: your playlists live on this phone, and the rest of your library is your Spotify library.
            if (tab == "Playlists") item { LocalPlaylistRows { openLocal = it } }
            item { SpotifyHomeSection() }
            return@LazyColumn
        }
        if (!signedIn) {
            if (tab == "Playlists") item { LocalPlaylistRows { openLocal = it } }
            item {
                EmptyState("Your music, everywhere", "Sign in to keep playlists, liked songs and followed artists in sync between the Wave app and the website.", action = "Sign in", onAction = nav.signIn)
            }
            return@LazyColumn
        }
        val l = lib.value
        if (l == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    if (lib.state is Load.Failed) Text((lib.state as Load.Failed).message, color = Wave.Muted) else WaveLoader()
                }
            }
            return@LazyColumn
        }

        when (tab) {
            "Playlists" -> {
                item {
                    LibraryRow(
                        title = "Liked Songs", subtitle = "${l.liked_tracks.size} songs",
                        art = { Box(Modifier.size(64.dp).glass(RoundedCornerShape(16.dp), strong = true), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Favorite, null, tint = Wave.Electric) } },
                    ) { tab = "Liked" }
                }
                if (l.playlists.isEmpty()) item { EmptyState("No playlists yet", "Create one and add songs from any track's menu.", action = "New playlist", onAction = { creating = true }) }
                items(l.playlists, key = { it.id }) { p ->
                    LibraryRow(p.name, "Playlist · ${p.track_count} songs · ${if (p.visibility == "public") "Public" else "Private"}", art = {
                        Artwork(p.artwork_url, p.id, Modifier.size(64.dp), RoundedCornerShape(16.dp))
                    }) { nav.playlist(p.id) }
                }
                item { SectionHeader("On this phone", Modifier.padding(top = 12.dp)) }
                item { LocalPlaylistRows { openLocal = it } }
            }
            "Liked" -> {
                if (l.liked_tracks.isEmpty()) item { EmptyState("No liked songs yet", "Tap the like button on any song to save it here.") }
                items(l.liked_tracks.size) { i ->
                    val t = l.liked_tracks[i]
                    TrackRow(t, onClick = { app.player.play(l.liked_tracks, i, "Liked Songs") }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        isCurrent = state.current?.id == t.id, isPlaying = state.isPlaying, onMore = { nav.trackActions(t) })
                }
            }
            "Albums" -> {
                if (l.saved_albums.isEmpty()) item { EmptyState("No saved albums", "Save albums and EPs to find them here.") }
                items(l.saved_albums, key = { it.id }) { a ->
                    LibraryRow(a.title, "${typeLabel(a.type)} · ${a.artist_name}", art = { Artwork(a.artwork_url, a.id, Modifier.size(64.dp), RoundedCornerShape(16.dp)) }) { nav.album(a.id) }
                }
            }
            "Artists" -> {
                if (l.following.isEmpty()) item { EmptyState("Not following anyone yet", "Follow musicians to hear about their new releases.") }
                items(l.following, key = { it.id }) { a ->
                    LibraryRow(a.display_name, if (a.is_musician) "Artist" else "Profile", badge = a.is_musician, art = { Artwork(a.avatar_url, a.id, Modifier.size(64.dp), CircleShape) }) { nav.artist(a.id) }
                }
            }
            "Recent" -> {
                if (l.recently_played.isEmpty()) item { EmptyState("Nothing played yet", "Songs you play on the app or website show up here.") }
                items(l.recently_played.size) { i ->
                    val t = l.recently_played[i]
                    TrackRow(t, onClick = { app.player.play(l.recently_played, i, "Recently played") }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        isCurrent = state.current?.id == t.id, isPlaying = state.isPlaying, onMore = { nav.trackActions(t) })
                }
            }
        }
    }
    if (creating) CreatePlaylistDialog(onDismiss = { creating = false }, onCreated = { nav.playlist(it) })
}

@Composable
private fun LibraryRow(title: String, subtitle: String, badge: Boolean = false, art: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        art()
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Wave.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (badge) { Spacer(Modifier.size(6.dp)); MusicianBadge(compact = true) }
            }
            Text(subtitle, color = Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ── listener's own music on this phone (never uploaded) ───────────────────
private val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
private fun DeviceMusic() {
    val context = LocalContext.current
    val app = WaveApp.instance
    val state by app.player.state.collectAsState()
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED) }
    var tracks by remember { mutableStateOf<List<Track>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    LaunchedEffect(granted) { if (granted) tracks = withContext(Dispatchers.IO) { queryDeviceAudio(context) } }

    Column {
        Row(
            Modifier.padding(horizontal = 20.dp).fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.PhoneAndroid, null, tint = Wave.Electric)
            Spacer(Modifier.size(12.dp))
            Text("Music stored on this phone. It plays locally in Wave and is never uploaded to the Wave catalogue.", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        when {
            !granted -> EmptyState("Play your own files", "Allow Wave to read music on this device.", action = "Allow access", onAction = { launcher.launch(audioPermission) })
            tracks == null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { WaveLoader() }
            tracks!!.isEmpty() -> EmptyState("No music files found", "MP3s and other audio in your Music folder will appear here.")
            else -> tracks!!.forEachIndexed { i, t ->
                TrackRow(t, onClick = { app.player.play(tracks!!, i, "On this device") }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    isCurrent = state.current?.id == t.id, isPlaying = state.isPlaying)
            }
        }
    }
}

private fun queryDeviceAudio(context: Context): List<Track> {
    val out = mutableListOf<Track>()
    val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
    )
    runCatching {
        context.contentResolver.query(uri, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")?.use { c ->
            val idI = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val tI = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val aI = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val alI = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val alIdI = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val dI = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            while (c.moveToNext() && out.size < 2000) {
                val id = c.getLong(idI)
                val content = ContentUris.withAppendedId(uri, id)
                val art = ContentUris.withAppendedId(android.net.Uri.parse("content://media/external/audio/albumart"), c.getLong(alIdI))
                val artist = c.getString(aI)?.takeIf { it != MediaStore.UNKNOWN_STRING } ?: "Unknown artist"
                out += Track(
                    id = "device-$id",
                    title = c.getString(tI) ?: "Untitled",
                    artist_name = artist,
                    album_title = c.getString(alI),
                    duration_sec = (c.getLong(dI) / 1000).toInt(),
                    artwork_url = art.toString(),
                    local_uri = content.toString(),
                )
            }
        }
    }
    return out
}

