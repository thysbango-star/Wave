package app.wave.android.ui.screens

import app.wave.android.data.LocalEntry
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wave.android.WaveApp
import app.wave.android.data.Track
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.Chip
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.glass
import app.wave.android.ui.components.openExternal
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.components.share
import app.wave.android.ui.components.siteLink
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.launch
import kotlinx.serialization.json.put

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Wave.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(label, color = Wave.White, style = MaterialTheme.typography.titleMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionsSheet(track: Track, onDismiss: () -> Unit) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val context = LocalContext.current
    var liked by remember { mutableStateOf(track.liked) }
    var addTo by remember { mutableStateOf(false) }
    var addLocal by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    val signedIn = app.account.signedIn

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Wave.Forest900) {
        Row(Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(track.artwork_url, track.id, Modifier.size(56.dp), RoundedCornerShape(14.dp))
            Column(Modifier.padding(start = 14.dp)) {
                Text(track.title, color = Wave.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist_name, color = Wave.Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (track.isExternal) {
                // Outside source (Audius): queue it here, and credit / link back to the artist's home.
                SheetAction(Icons.Rounded.PlaylistPlay, "Play next") { app.player.enqueue(track, next = true); onDismiss() }
                SheetAction(Icons.Rounded.QueueMusic, "Add to queue") { app.player.enqueue(track, next = false); onDismiss() }
                SheetAction(Icons.Rounded.PlaylistAdd, "Add to playlist") { addLocal = true }
                track.external_artist_url?.let { url -> SheetAction(Icons.Rounded.Person, "${track.artist_name} on Audius") { openExternal(context, url) } }
                track.external_url?.let { url -> SheetAction(Icons.Rounded.OpenInNew, "Open on Audius") { openExternal(context, url) } }
                SheetAction(Icons.Rounded.Share, "Share") { share(context, "${track.title} — ${track.artist_name}", track.external_url) }
                Spacer(Modifier.height(24.dp))
                return@Column
            }
            SheetAction(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) "Remove from Liked Songs" else "Like") {
                if (!signedIn) { onDismiss(); nav.signIn() } else app.account.toggleLike(track.copy(liked = liked)) { liked = it.liked }
            }
            SheetAction(Icons.Rounded.PlaylistPlay, "Play next") { app.player.enqueue(track, next = true); onDismiss() }
            SheetAction(Icons.Rounded.QueueMusic, "Add to queue") { app.player.enqueue(track, next = false); onDismiss() }
            // Without a Wave account, playlists live on this phone (and still work).
            SheetAction(Icons.Rounded.PlaylistAdd, "Add to playlist") { if (!signedIn || !track.isWave) addLocal = true else addTo = true }
            if (track.artist_id.isNotBlank()) SheetAction(Icons.Rounded.Person, "Go to artist") { onDismiss(); nav.artist(track.artist_id) }
            track.album_id?.let { id -> SheetAction(Icons.Rounded.Album, "Go to album") { onDismiss(); nav.album(id) } }
            SheetAction(Icons.Rounded.Info, "Song details") { onDismiss(); nav.track(track.id) }
            SheetAction(Icons.Rounded.Share, "Share") { share(context, "${track.title} — ${track.artist_name}", siteLink("Track", track.id)) }
            track.spotify_url?.let { url -> SheetAction(Icons.Rounded.OpenInNew, "Open in Spotify") { openExternal(context, url) } }
            if (!track.is_owner) SheetAction(Icons.Rounded.Flag, "Report") { report = true }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (addTo) AddToPlaylistSheet(track) { addTo = false; onDismiss() }
    if (addLocal) AddToLocalSheet(LocalEntry(track = track)) { addLocal = false; onDismiss() }
    if (report) ReportDialog("track", track.id, track.title) { report = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(track: Track, onDismiss: () -> Unit) {
    val app = WaveApp.instance
    val scope = rememberCoroutineScope()
    val lib = rememberLoad("addTo") { app.api.library() }
    var creating by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Wave.Forest900) {
        Text("Add to playlist", color = Wave.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
        status?.let { Text(it, color = Wave.Electric, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) }
        SheetAction(Icons.Rounded.Add, "New playlist") { creating = true }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            lib.value?.playlists?.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(RoundedCornerShape(18.dp)).clickable {
                        scope.launch {
                            status = runCatching { app.api.addToPlaylist(p.id, track.id) }
                                .fold({ app.account.changed(); "Added to ${p.name}" }, { it.message })
                            if (status?.startsWith("Added") == true) onDismiss()
                        }
                    }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(p.artwork_url, p.id, Modifier.size(44.dp), RoundedCornerShape(12.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(p.name, color = Wave.White, style = MaterialTheme.typography.titleSmall)
                        Text("${p.track_count} songs · ${if (p.visibility == "public") "Public" else "Private"}", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
    if (creating) CreatePlaylistDialog(initialTrack = track, onDismiss = { creating = false }, onCreated = { onDismiss() })
}

@Composable
fun waveFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Wave.Electric,
    unfocusedBorderColor = Wave.GlassBorder,
    focusedLabelColor = Wave.Electric,
    unfocusedLabelColor = Wave.Muted,
    cursorColor = Wave.Electric,
    focusedTextColor = Wave.White,
    unfocusedTextColor = Wave.White,
    focusedContainerColor = Wave.Glass,
    unfocusedContainerColor = Wave.Glass,
)

@Composable
fun CreatePlaylistDialog(initialTrack: Track? = null, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    val app = WaveApp.instance
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var public by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Wave.Forest900,
        title = { Text("New playlist", color = Wave.White) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(desc, { desc = it }, label = { Text("Description (optional)") }, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Public playlist", color = Wave.White, modifier = Modifier.weight(1f))
                    Switch(public, { public = it }, colors = SwitchDefaults.colors(checkedTrackColor = Wave.Electric, checkedThumbColor = Wave.Ink))
                }
                error?.let { Text(it, color = Wave.Danger) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    runCatching { app.api.createPlaylist(name, desc, public, listOfNotNull(initialTrack?.id)) }
                        .onSuccess { app.account.changed(); onCreated(it.id); onDismiss() }
                        .onFailure { error = it.message; busy = false }
                }
            }) { Text("Create", color = Wave.Electric) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Wave.Muted) } },
    )
}

private val REASONS = listOf("copyright" to "Copyright", "abuse" to "Abusive", "spam" to "Spam", "explicit_unlabelled" to "Unlabelled explicit", "impersonation" to "Impersonation", "other" to "Other")

@Composable
fun ReportDialog(targetType: String, targetId: String, label: String, onDismiss: () -> Unit) {
    val app = WaveApp.instance
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf("copyright") }
    var details by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(app.account.me.value?.email ?: "") }
    var original by remember { mutableStateOf("") }
    var goodFaith by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Wave.Forest900,
        title = { Text("Report “$label”", color = Wave.White) },
        text = {
            if (result != null) {
                Text(result!!, color = Wave.White)
            } else Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Reason", color = Wave.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                REASONS.chunked(2).forEach { row ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        row.forEach { (k, v) -> Chip(v, reason == k) { reason = k }; Spacer(Modifier.width(6.dp)) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (reason == "copyright") {
                    OutlinedTextField(original, { original = it }, label = { Text("Your original work (title / link)") }, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                    Spacer(Modifier.height(6.dp))
                }
                OutlinedTextField(details, { details = it }, label = { Text("Details") }, minLines = 3, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(email, { email = it }, label = { Text("Contact email") }, singleLine = true, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                if (reason == "copyright") Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(goodFaith, { goodFaith = it }, colors = CheckboxDefaults.colors(checkedColor = Wave.Electric, checkmarkColor = Wave.Ink))
                    Text("I believe in good faith that this use isn't authorised by the rights owner, and the information here is accurate.", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (result != null) TextButton(onClick = onDismiss) { Text("Done", color = Wave.Electric) }
            else TextButton(enabled = !busy && email.isNotBlank() && (reason != "copyright" || goodFaith), onClick = {
                busy = true
                scope.launch {
                    result = runCatching {
                        app.api.call("report", kotlinx.serialization.json.buildJsonObject {
                            put("target_type", targetType); put("target_id", targetId); put("reason", reason)
                            put("details", details); put("contact_email", email); put("original_work", original); put("good_faith", goodFaith)
                        })
                    }.fold({ "Thanks — the Wave team will review this report." }, { it.message ?: "Couldn't send the report." })
                    busy = false
                }
            }) { Text("Send report", color = Wave.Electric) }
        },
        dismissButton = { if (result == null) TextButton(onClick = onDismiss) { Text("Cancel", color = Wave.Muted) } },
    )
}
