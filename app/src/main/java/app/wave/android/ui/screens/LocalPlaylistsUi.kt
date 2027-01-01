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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wave.android.WaveApp
import app.wave.android.data.LocalEntry
import app.wave.android.data.LocalPlaylist
import app.wave.android.data.LocalPlaylists
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.EmptyState
import app.wave.android.ui.components.glass
import app.wave.android.ui.theme.Wave

/** Plays [entries] from [index]: Spotify songs through Spotify, the rest through Wave's player (each with its own kind). */
fun playLocal(entries: List<LocalEntry>, index: Int, name: String) {
    val app = WaveApp.instance
    val start = entries.getOrNull(index) ?: return
    if (start.isSpotify) {
        val sp = entries.mapNotNull { it.sp }
        app.spotifyPlayer.play(sp, sp.indexOfFirst { it.uri == start.sp?.uri }.coerceAtLeast(0))
    } else {
        app.spotifyPlayer.pauseIfPlaying()
        val tracks = entries.mapNotNull { it.track }
        app.player.play(tracks, tracks.indexOfFirst { it.id == start.track?.id && it.local_uri == start.track?.local_uri }.coerceAtLeast(0), name)
    }
}

/** Your playlists on this phone, as rows, with a way to make a new one. */
@Composable
fun LocalPlaylistRows(onOpen: (String) -> Unit) {
    val lists by LocalPlaylists.all.collectAsState()
    var creating by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(20.dp)).clickable { creating = true }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(Wave.Electric), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = Wave.Ink, modifier = Modifier.size(28.dp)) }
            Text("New playlist", color = Wave.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 14.dp))
        }
        if (lists.isEmpty()) EmptyState("No playlists yet", "Make one, then add songs from the player or by holding a song.")
        lists.forEach { p ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(20.dp)).clickable { onOpen(p.id) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                PlaylistArt(p, 56.dp)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(p.name, color = Wave.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Playlist · ${p.entries.size} song${if (p.entries.size == 1) "" else "s"}", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    if (creating) NewLocalPlaylistDialog(null, onDismiss = { creating = false }) { onOpen(it) }
}

@Composable
private fun PlaylistArt(p: LocalPlaylist, size: Dp) {
    val art = p.art
    if (art != null) Artwork(art, p.id, Modifier.size(size), RoundedCornerShape(14.dp))
    else Box(Modifier.size(size).glass(RoundedCornerShape(14.dp), strong = true), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.QueueMusic, null, tint = Wave.Electric) }
}

/** One playlist: play, shuffle, rename, delete, and every song with a way to take it out. */
@Composable
fun LocalPlaylistScreen(id: String, bottomPadding: Dp, onBack: () -> Unit) {
    val lists by LocalPlaylists.all.collectAsState()
    val p = lists.firstOrNull { it.id == id }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    if (p == null) { Box(Modifier.fillMaxSize()) { EmptyState("Playlist not found", "It may have been deleted.", action = "Back", onAction = onBack) }; return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        item {
            Row(Modifier.statusBarsPadding().padding(start = 8.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Rounded.Close, "Back", tint = Wave.White) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { renaming = true }) { Icon(Icons.Rounded.Edit, "Rename", tint = Wave.White) }
                IconButton(onClick = { deleting = true }) { Icon(Icons.Rounded.DeleteOutline, "Delete playlist", tint = Wave.White) }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PlaylistArt(p, 200.dp)
                Spacer(Modifier.height(16.dp))
                Text(p.name, color = Wave.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${p.entries.size} song${if (p.entries.size == 1) "" else "s"} · on this phone", color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(60.dp).clip(CircleShape).background(Wave.Electric).clickable(enabled = p.entries.isNotEmpty()) { playLocal(p.entries, 0, p.name) },
                        contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PlayArrow, "Play", tint = Wave.Ink, modifier = Modifier.size(32.dp)) }
                    Box(Modifier.size(60.dp).glass(CircleShape).clickable(enabled = p.entries.isNotEmpty()) { val s = p.entries.shuffled(); playLocal(s, 0, p.name) },
                        contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Shuffle, "Shuffle", tint = Wave.White, modifier = Modifier.size(26.dp)) }
                }
            }
            if (p.entries.isEmpty()) EmptyState("Nothing here yet", "While a song plays, tap Add to playlist. Or hold any Spotify song.")
        }
        items(p.entries, key = { it.key }) { e ->
            val i = p.entries.indexOf(e)
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(20.dp)).clickable { playLocal(p.entries, i, p.name) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Artwork(e.art, e.key, Modifier.size(52.dp), RoundedCornerShape(12.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(e.title, color = Wave.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (e.isSpotify) { Box(Modifier.size(6.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(0xFF1ED760))); Spacer(Modifier.width(5.dp)) }
                        Text(e.artist, color = Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = { LocalPlaylists.remove(p.id, e.key) }) { Icon(Icons.Rounded.Close, "Remove from playlist", tint = Wave.Muted) }
            }
        }
    }
    if (renaming) NameDialog("Rename playlist", p.name, onDismiss = { renaming = false }) { LocalPlaylists.rename(p.id, it); renaming = false }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, containerColor = Wave.Forest900,
        title = { Text("Delete “${p.name}”?", color = Wave.White) }, text = { Text("The songs stay where they are; only this playlist goes.", color = Wave.Muted) },
        confirmButton = { TextButton(onClick = { deleting = false; LocalPlaylists.delete(p.id); onBack() }) { Text("Delete", color = Wave.Danger) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel", color = Wave.Muted) } })
}

/** "Add to playlist" for any song: pick one of your playlists, or make a new one with the song in it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToLocalSheet(entry: LocalEntry, onDismiss: () -> Unit) {
    val lists by LocalPlaylists.all.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var added by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Wave.Forest900) {
        Text("Add to playlist", color = Wave.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
        Text(entry.title, color = Wave.Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
        added?.let { Text(it, color = Wave.Electric, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(RoundedCornerShape(18.dp)).clickable { creating = true }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Wave.Electric), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = Wave.Ink) }
                Text("New playlist", color = Wave.White, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 12.dp))
            }
            lists.forEach { p ->
                val has = p.entries.any { it.key == entry.key }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(RoundedCornerShape(18.dp)).clickable {
                        if (LocalPlaylists.add(p.id, entry)) { added = "Added to ${p.name}"; onDismiss() } else added = "Already in ${p.name}"
                    }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaylistArt(p, 44.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(p.name, color = Wave.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.entries.size} songs", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    if (has) Icon(Icons.Rounded.Check, "Already added", tint = Wave.Electric)
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
    if (creating) NewLocalPlaylistDialog(entry, onDismiss = { creating = false }) { onDismiss() }
}

@Composable
fun NewLocalPlaylistDialog(first: LocalEntry?, onDismiss: () -> Unit, onCreated: (String) -> Unit) =
    NameDialog("New playlist", "", onDismiss) { name -> val p = LocalPlaylists.create(name, first); onDismiss(); onCreated(p.id) }

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Wave.Forest900,
        title = { Text(title, color = Wave.White) },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp)) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onDone(name) }) { Text(if (initial.isEmpty()) "Create" else "Save", color = Wave.Electric) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Wave.Muted) } })
}
