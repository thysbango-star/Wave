package app.wave.android.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wave.android.WaveApp
import app.wave.android.data.Album
import app.wave.android.data.Media
import app.wave.android.data.PickedFile
import app.wave.android.data.StudioPage
import app.wave.android.data.Track
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.Chip
import app.wave.android.ui.components.EmptyState
import app.wave.android.ui.components.LoadContent
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.PillButton
import app.wave.android.ui.components.SectionHeader
import app.wave.android.ui.components.StatusTag
import app.wave.android.ui.components.TrackRow
import app.wave.android.ui.components.formatCount
import app.wave.android.ui.components.glass
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.components.typeLabel
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val STUDIO_TABS = listOf("Overview", "My Tracks", "Drafts", "Published", "Private", "Albums")

@Composable
fun StudioScreen(bottomPadding: Dp) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val me by app.account.me.collectAsState()
    val version by app.account.version.collectAsState()
    var tab by rememberSaveable { mutableStateOf("Overview") }
    val page = rememberLoad(version) { app.api.studio() }

    if (me?.can_publish != true) {
        Column {
            ScreenTitleBar("Musician Studio", nav.back)
            EmptyState("Studio is for Wave Musicians", "Apply from your profile. Once an admin approves you, Studio unlocks here and on the website.", action = "Apply now", onAction = { nav.route("apply") })
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitleBar("Musician Studio", nav.back)
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(STUDIO_TABS) { t -> Chip(t, tab == t) { tab = t } }
        }
        Spacer(Modifier.height(8.dp))
        LoadContent(page) { s ->
            when (tab) {
                "Overview" -> StudioOverview(s, bottomPadding)
                "Albums" -> StudioAlbums(s, bottomPadding)
                else -> StudioTracks(
                    s.tracks.filter {
                        when (tab) { "Drafts" -> it.status == "draft"; "Published" -> it.status == "published"; "Private" -> it.status == "private"; else -> true }
                    },
                    bottomPadding,
                    uploadsEnabled = s.limits.uploads_enabled,
                )
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
        Text(value, color = Wave.White, style = MaterialTheme.typography.headlineMedium)
        Text(label, color = Wave.Muted, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun StudioOverview(s: StudioPage, bottomPadding: Dp) {
    val nav = LocalNav.current
    LazyColumn(contentPadding = PaddingValues(bottom = bottomPadding)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Upload music", { nav.route("upload/new") }, Modifier.fillMaxWidth(), icon = Icons.Rounded.CloudUpload, enabled = s.limits.uploads_enabled)
                if (!s.limits.uploads_enabled) Text("Uploads are paused by the Wave team right now.", color = Wave.Warning, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Plays", formatCount(s.stats.total_plays), Modifier.weight(1f))
                    StatTile("Likes", formatCount(s.stats.total_likes), Modifier.weight(1f))
                    StatTile("Followers", formatCount(s.stats.followers), Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Public", "${s.stats.published}", Modifier.weight(1f))
                    StatTile("Private", "${s.stats.private}", Modifier.weight(1f))
                    StatTile("Drafts", "${s.stats.drafts}", Modifier.weight(1f))
                }
                if (s.stats.taken_down > 0) Text("${s.stats.taken_down} track(s) taken down by moderation.", color = Wave.Danger, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            SectionHeader("Plays · last 28 days")
            PlaysChart(s.stats.plays_28d.map { it.plays })
        }
        if (s.stats.top_tracks.isNotEmpty()) {
            item { SectionHeader("Top tracks") }
            items(s.stats.top_tracks, key = { it.id }) { t ->
                TrackRow(t, onClick = { nav.route("upload/${t.id}") }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    subtitle = "${formatCount(t.play_count)} plays · ${formatCount(t.like_count)} likes")
            }
        }
        if (s.tracks.isEmpty()) item { EmptyState("Your first release starts here", "Upload an MP3, add artwork and publish it to Wave — or keep it private.") }
    }
}

@Composable
private fun PlaysChart(values: List<Int>) {
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
        if (values.all { it == 0 }) {
            Text("No plays yet. Share your releases to get started.", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
        }
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            if (values.isEmpty()) return@Canvas
            val gap = size.width * 0.012f
            val w = (size.width - gap * (values.size - 1)) / values.size
            values.forEachIndexed { i, v ->
                val h = (size.height * v / max).coerceAtLeast(w.coerceAtMost(6f))
                drawRoundRect(
                    if (i == values.lastIndex) Wave.Electric else Wave.Electric.copy(alpha = 0.45f),
                    Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(w / 2, w / 2),
                )
            }
        }
        Row {
            Text("28 days ago", color = Wave.Faint, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
            Text("Today · ${values.lastOrNull() ?: 0}", color = Wave.Faint, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun StudioTracks(tracks: List<Track>, bottomPadding: Dp, uploadsEnabled: Boolean) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<Track?>(null) }
    LazyColumn(contentPadding = PaddingValues(bottom = bottomPadding)) {
        item {
            PillButton("Upload music", { nav.route("upload/new") }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), icon = Icons.Rounded.CloudUpload, enabled = uploadsEnabled)
        }
        if (tracks.isEmpty()) item { EmptyState("Nothing here", "Tracks in this section will appear here.") }
        items(tracks, key = { it.id }) { t ->
            TrackRow(
                t, onClick = { nav.route("upload/${t.id}") },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                subtitle = "${formatCount(t.play_count)} plays · ${formatCount(t.like_count)} likes",
                trailing = {
                    if (t.status != "taken_down") {
                        val next = if (t.status == "published") "private" else "public"
                        TextButton(onClick = {
                            scope.launch { runCatching { app.api.call("updateTrack", buildJsonObject { put("id", t.id); put("mode", next) }) }; app.account.changed() }
                        }) { Text(if (t.status == "published") "Unpublish" else "Publish", color = Wave.Electric, style = MaterialTheme.typography.labelMedium) }
                    }
                    IconButton(onClick = { confirm = t }) { Icon(Icons.Rounded.Delete, "Delete", tint = Wave.Muted) }
                },
            )
        }
    }
    confirm?.let { t ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = Wave.Forest900,
            title = { Text("Delete “${t.title}”?", color = Wave.White) },
            text = { Text("It will be removed from Wave, playlists and your albums. This can't be undone.", color = Wave.Muted) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { runCatching { app.api.call("deleteTrack", buildJsonObject { put("id", t.id) }) }; app.account.changed(); confirm = null }
                }) { Text("Delete", color = Wave.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel", color = Wave.Muted) } },
        )
    }
}

// ── albums / EPs ───────────────────────────────────────────────────────────
@Composable
private fun StudioAlbums(s: StudioPage, bottomPadding: Dp) {
    var editing by remember { mutableStateOf<Album?>(null) }
    var creating by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(bottom = bottomPadding)) {
        item { PillButton("New album / EP / single", { creating = true }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), icon = Icons.Rounded.Add, primary = false) }
        if (s.albums.isEmpty()) item { EmptyState("No releases yet", "Group tracks into an album, EP or single.") }
        items(s.albums, key = { it.id }) { a ->
            Row(Modifier.fillMaxWidth().clickable { editing = a }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(a.artwork_url, a.id, Modifier.size(64.dp), RoundedCornerShape(16.dp))
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(a.title, color = Wave.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${typeLabel(a.type)} · ${a.track_ids.size} tracks", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                    a.status?.let { StatusTag(it) }
                }
            }
        }
    }
    if (creating) AlbumDialog(null, s.tracks) { creating = false }
    editing?.let { AlbumDialog(it, s.tracks) { editing = null } }
}

@Composable
private fun AlbumDialog(album: Album?, myTracks: List<Track>, onDismiss: () -> Unit) {
    val app = WaveApp.instance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(album?.title ?: "") }
    var type by remember { mutableStateOf(album?.type ?: "album") }
    var desc by remember { mutableStateOf(album?.description ?: "") }
    var genre by remember { mutableStateOf(album?.genre ?: "") }
    var date by remember { mutableStateOf(album?.release_date ?: "") }
    var mode by remember { mutableStateOf(when (album?.status) { "published" -> "public"; "private" -> "private"; else -> "draft" }) }
    var artwork by remember { mutableStateOf(album?.artwork_url) }
    var selected by remember { mutableStateOf(album?.track_ids ?: emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            runCatching {
                val (bytes, _) = withContext(Dispatchers.Default) { Media.prepareImage(context, uri, square = true) }
                app.api.upload("artwork", "artwork.jpg", "image/jpeg", bytes) {}.await().file_ref
            }.onSuccess { artwork = it }.onFailure { error = it.message }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Wave.Forest900,
        title = { Text(if (album == null) "New release" else "Edit release", color = Wave.White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(artwork, album?.id ?: title, Modifier.size(72.dp).clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, RoundedCornerShape(16.dp), icon = Icons.Rounded.Image)
                    Spacer(Modifier.width(12.dp))
                    Text("Tap to set square artwork", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("single" to "Single", "ep" to "EP", "album" to "Album").forEach { (k, v) -> Chip(v, type == k) { type = k } } }
                OutlinedTextField(genre, { genre = it }, label = { Text("Genre") }, singleLine = true, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                OutlinedTextField(date, { date = it.take(10) }, label = { Text("Release date (YYYY-MM-DD)") }, singleLine = true, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("draft" to "Draft", "public" to "Public", "private" to "Private").forEach { (k, v) -> Chip(v, mode == k) { mode = k } } }
                if (album != null && myTracks.isNotEmpty()) {
                    Text("Tracks (in order)", color = Wave.Muted, style = MaterialTheme.typography.labelMedium)
                    myTracks.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(t.id in selected, { on -> selected = if (on) selected + t.id else selected - t.id }, colors = CheckboxDefaults.colors(checkedColor = Wave.Electric, checkmarkColor = Wave.Ink))
                            Text(t.title, color = Wave.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (t.id in selected) Text("#${selected.indexOf(t.id) + 1}", color = Wave.Electric, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                error?.let { Text(it, color = Wave.Danger) }
                if (album != null) TextButton(onClick = { confirmDelete = true }) { Text("Delete release", color = Wave.Danger) }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && !busy && (date.isBlank() || Regex("""\d{4}-\d{2}-\d{2}""").matches(date)), onClick = {
                busy = true
                scope.launch {
                    val body: JsonObjectBuilder.() -> Unit = {
                        put("title", title); put("type", type); put("description", desc); put("genre", genre)
                        put("release_date", date); put("mode", mode); put("artwork_url", artwork ?: "")
                    }
                    runCatching {
                        if (album == null) app.api.call("createAlbum", buildJsonObject(body))
                        else app.api.call("updateAlbum", buildJsonObject { put("id", album.id); body(); put("track_ids", app.api.stringArray(selected)) })
                    }.onSuccess { app.account.changed(); onDismiss() }.onFailure { error = it.message }
                    busy = false
                }
            }) { Text("Save", color = Wave.Electric) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Wave.Muted) } },
    )
    if (confirmDelete && album != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        containerColor = Wave.Forest900,
        title = { Text("Delete “${album.title}”?", color = Wave.White) },
        text = { Text("The tracks stay in your Studio as singles.", color = Wave.Muted) },
        confirmButton = {
            TextButton(onClick = {
                scope.launch { runCatching { app.api.call("deleteAlbum", buildJsonObject { put("id", album.id) }) }; app.account.changed(); onDismiss() }
            }) { Text("Delete", color = Wave.Danger) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = Wave.Muted) } },
    )
}

// ── upload / edit wizard ───────────────────────────────────────────────────
private enum class UpState { Idle, Uploading, Done, Failed }

@Composable
fun UploadScreen(trackId: String) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val editing = trackId != "new"
    val studio = rememberLoad("studio-upload") { app.api.studio() }
    val existing = studio.value?.tracks?.firstOrNull { it.id == trackId }
    val maxMb = studio.value?.limits?.max_upload_mb ?: 50

    var step by rememberSaveable { mutableIntStateOf(if (editing) 3 else 1) }
    var initialised by remember { mutableStateOf(!editing) }

    // audio
    var audioFile by remember { mutableStateOf<PickedFile?>(null) }
    var audioRef by remember { mutableStateOf<String?>(null) }
    var audioState by remember { mutableStateOf(UpState.Idle) }
    var audioProgress by remember { mutableFloatStateOf(0f) }
    var audioError by remember { mutableStateOf<String?>(null) }
    var duration by remember { mutableIntStateOf(0) }
    var audioHandle by remember { mutableStateOf<app.wave.android.data.WaveApi.UploadHandle?>(null) }
    // artwork
    var artPreview by remember { mutableStateOf<Bitmap?>(null) }
    var artUrl by remember { mutableStateOf<String?>(null) }
    var artState by remember { mutableStateOf(UpState.Idle) }
    var artError by remember { mutableStateOf<String?>(null) }
    // info
    var title by remember { mutableStateOf("") }
    var albumId by remember { mutableStateOf<String?>(null) }
    var genre by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var lyrics by remember { mutableStateOf("") }
    var explicit by remember { mutableStateOf(false) }
    var spotify by remember { mutableStateOf("") }
    // visibility / publish
    var visibility by remember { mutableStateOf("public") }
    var rights by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(existing) {
        if (existing != null && !initialised) {
            title = existing.title; albumId = existing.album_id; genre = existing.genre ?: ""; desc = existing.description
            date = existing.release_date ?: ""; lyrics = existing.lyrics; explicit = existing.explicit; spotify = existing.spotify_url ?: ""
            artUrl = existing.artwork_url; duration = existing.duration_sec
            visibility = if (existing.status == "private") "private" else "public"
            rights = true
            initialised = true
        }
    }

    fun startAudioUpload(f: PickedFile) {
        audioError = null
        audioState = UpState.Uploading
        audioProgress = 0f
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { Media.readBytes(context, f.uri) }
                if (!Media.looksLikeMp3(bytes)) error("That file isn't a valid MP3.")
                duration = withContext(Dispatchers.IO) { Media.durationSec(context, f.uri) }
                val h = app.api.upload("audio", f.name, "audio/mpeg", bytes) { audioProgress = it }
                audioHandle = h
                audioRef = h.await().file_ref
                audioState = UpState.Done
            } catch (e: Exception) {
                audioState = UpState.Failed
                audioError = if (e.message == "Cancelled") "Upload cancelled." else e.message ?: "Upload failed."
            } finally {
                audioHandle = null
            }
        }
    }

    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val f = Media.describe(context, uri)
            audioFile = f
            audioRef = null
            when {
                !f.name.endsWith(".mp3", ignoreCase = true) -> { audioState = UpState.Failed; audioError = "Wave accepts MP3 files only." }
                f.size > maxMb * 1024L * 1024L -> { audioState = UpState.Failed; audioError = "This file is ${Media.formatSize(f.size)}. The limit is $maxMb MB." }
                else -> startAudioUpload(f)
            }
            if (title.isBlank()) title = f.name.substringBeforeLast('.').replace('_', ' ')
        }
    }
    val pickArt = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            artError = null
            artState = UpState.Uploading
            runCatching {
                val (bytes, bmp) = withContext(Dispatchers.Default) { Media.prepareImage(context, uri, square = true) }
                artPreview = bmp
                app.api.upload("artwork", "artwork.jpg", "image/jpeg", bytes) {}.await().file_ref
            }.onSuccess { artUrl = it; artState = UpState.Done }.onFailure { artState = UpState.Failed; artError = it.message }
        }
    }

    fun save(mode: String) {
        saving = true
        saveError = null
        scope.launch {
            runCatching {
                app.api.call(if (editing) "updateTrack" else "createTrack", buildJsonObject {
                    if (editing) put("id", trackId)
                    audioRef?.let { put("audio_uri", it); put("duration_sec", duration) }
                    put("title", title); put("genre", genre); put("description", desc); put("release_date", date)
                    put("lyrics", lyrics); put("explicit", explicit); put("spotify_url", spotify.trim()); put("artwork_url", artUrl ?: "")
                    put("album_id", albumId ?: ""); put("mode", mode); put("rights_confirmed", rights)
                    if (!editing) put("file_size", audioFile?.size ?: 0L)
                })
            }.onSuccess { app.account.changed(); nav.back() }.onFailure { saveError = it.message }
            saving = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitleBar(if (editing) "Edit track" else "Upload music", nav.back)
        // step indicator
        Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Audio", "Artwork", "Info", "Visibility", "Publish").forEachIndexed { i, label ->
                Column(Modifier.weight(1f).clickable(enabled = editing || i + 1 < step) { step = i + 1 }) {
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i + 1 <= step) Wave.Electric else Wave.Glass))
                    Text(label, color = if (i + 1 == step) Wave.White else Wave.Faint, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (step) {
                1 -> {
                    StepTitle("Step 1 — Audio", if (editing) "Optional: replace the audio file." else "Choose an MP3 up to $maxMb MB.")
                    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).clickable(enabled = audioState != UpState.Uploading) { pickAudio.launch("audio/mpeg") }.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AudioFile, null, tint = Wave.Electric, modifier = Modifier.size(36.dp))
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(audioFile?.name ?: "Select an MP3", color = Wave.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(audioFile?.let { Media.formatSize(it.size) + if (duration > 0) " · ${duration / 60}:%02d".format(duration % 60) else "" } ?: "Tap to browse", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (audioState == UpState.Uploading) {
                            Spacer(Modifier.height(14.dp))
                            LinearProgressIndicator(progress = { audioProgress }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)), color = Wave.Electric, trackColor = Wave.Glass)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Uploading ${(audioProgress * 100).toInt()}%", color = Wave.Muted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                TextButton(onClick = { audioHandle?.cancel() }) { Text("Cancel", color = Wave.Danger) }
                            }
                        }
                        if (audioState == UpState.Done) Text("Uploaded securely ✓", color = Wave.Electric, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
                        if (audioState == UpState.Failed) {
                            Text(audioError ?: "Upload failed.", color = Wave.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
                            val f = audioFile
                            if (f != null && f.name.endsWith(".mp3", true) && f.size <= maxMb * 1024L * 1024L) {
                                TextButton(onClick = { startAudioUpload(f) }) { Icon(Icons.Rounded.Refresh, null, tint = Wave.Electric); Text(" Retry", color = Wave.Electric) }
                            }
                        }
                    }
                }
                2 -> {
                    StepTitle("Step 2 — Artwork", "Square artwork looks best. We crop to a centred square automatically.")
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).border(1.dp, Wave.GlassBorder, RoundedCornerShape(28.dp))
                            .clickable { pickArt.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = artPreview
                        if (bmp != null) Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Artwork(artUrl, title.ifBlank { "new" }, Modifier.fillMaxSize(), RoundedCornerShape(28.dp), icon = Icons.Rounded.Image)
                        if (artState == UpState.Uploading) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) { Text("Uploading…", color = Wave.White) }
                    }
                    PillButton(if (artUrl == null) "Choose artwork" else "Replace artwork", { pickArt.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth(), primary = false, icon = Icons.Rounded.Image)
                    artError?.let { Text(it, color = Wave.Danger) }
                }
                3 -> {
                    StepTitle("Step 3 — Track information", null)
                    Field("Song title", title) { title = it }
                    Text("Artist: ${app.account.me.value?.display_name ?: ""} (your artist name — change it in your profile)", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                    val albums = studio.value?.albums.orEmpty()
                    if (albums.isNotEmpty()) {
                        Text("Album / EP", color = Wave.Muted, style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item { Chip("Single (no album)", albumId == null) { albumId = null } }
                            items(albums, key = { it.id }) { a -> Chip(a.title, albumId == a.id) { albumId = a.id } }
                        }
                    }
                    Field("Genre", genre) { genre = it }
                    Field("Release date (YYYY-MM-DD)", date) { date = it.take(10) }
                    Field("Description", desc, lines = 3) { desc = it }
                    Field("Lyrics (optional)", lyrics, lines = 6) { lyrics = it }
                    Field("Spotify link (optional, link-out only)", spotify) { spotify = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Explicit content", color = Wave.White, modifier = Modifier.weight(1f))
                        Switch(explicit, { explicit = it }, colors = SwitchDefaults.colors(checkedTrackColor = Wave.Electric, checkedThumbColor = Wave.Ink))
                    }
                }
                4 -> {
                    StepTitle("Step 4 — Visibility", null)
                    VisibilityCard(Icons.Rounded.Public, "Public", "Appears in Wave search, on your artist profile and in discovery. Can be shared and added to public playlists.", visibility == "public") { visibility = "public" }
                    VisibilityCard(Icons.Rounded.Lock, "Private", "Only you can see and play it. Hidden from search, your public profile and every public link — even inside public playlists.", visibility == "private") { visibility = "private" }
                }
                5 -> {
                    StepTitle("Step 5 — Publish", null)
                    Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(artUrl, title.ifBlank { "new" }, Modifier.size(64.dp), RoundedCornerShape(14.dp))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(title.ifBlank { "Untitled" }, color = Wave.White, style = MaterialTheme.typography.titleMedium)
                            Text(listOfNotNull(genre.ifBlank { null }, if (explicit) "Explicit" else null, if (visibility == "public") "Public" else "Private").joinToString(" · "), color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(rights, { rights = it }, colors = CheckboxDefaults.colors(checkedColor = Wave.Electric, checkmarkColor = Wave.Ink))
                        Text("I own this recording or have permission to distribute it on Wave.", color = Wave.White, style = MaterialTheme.typography.bodyMedium)
                    }
                    val audioOk = editing || audioState == UpState.Done
                    val ready = audioOk && title.isNotBlank() && rights && !saving && audioState != UpState.Uploading && artState != UpState.Uploading
                    if (!audioOk) Text("Finish uploading the MP3 in step 1 first.", color = Wave.Warning, style = MaterialTheme.typography.bodySmall)
                    if (title.isBlank()) Text("Add a song title in step 3.", color = Wave.Warning, style = MaterialTheme.typography.bodySmall)
                    saveError?.let { Text(it, color = Wave.Danger) }
                    PillButton("Publish publicly", { save("public") }, Modifier.fillMaxWidth(), enabled = ready, loading = saving)
                    PillButton("Save as private", { save("private") }, Modifier.fillMaxWidth(), primary = false, enabled = ready)
                    PillButton("Save draft", { save("draft") }, Modifier.fillMaxWidth(), primary = false, enabled = ready)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step > 1) PillButton("Back", { step-- }, Modifier.weight(1f), primary = false)
            if (step < 5) PillButton("Next", { step++ }, Modifier.weight(1f), enabled = step != 1 || editing || audioState == UpState.Done || audioState == UpState.Uploading)
        }
    }
}

@Composable
private fun StepTitle(title: String, sub: String?) {
    Text(title, color = Wave.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
    if (sub != null) Text(sub, color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Field(label: String, value: String, lines: Int = 1, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = lines == 1, minLines = lines,
        modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp),
    )
}

@Composable
private fun VisibilityCard(icon: ImageVector, title: String, body: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(if (selected) Wave.Electric.copy(alpha = 0.14f) else Wave.Glass)
            .border(1.5.dp, if (selected) Wave.Electric else Wave.GlassBorder, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) Wave.Electric else Wave.White, modifier = Modifier.size(28.dp))
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, color = Wave.White, style = MaterialTheme.typography.titleMedium)
            Text(body, color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}
