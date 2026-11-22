package app.wave.android.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wave.android.BuildConfig
import app.wave.android.WaveApp
import app.wave.android.data.AdminApplication
import app.wave.android.data.AdminReport
import app.wave.android.data.AdminStats
import app.wave.android.data.Artist
import app.wave.android.data.Settings
import app.wave.android.data.Track
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.Chip
import app.wave.android.ui.components.EmptyState
import app.wave.android.ui.components.LoadContent
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.PillButton
import app.wave.android.ui.components.SectionHeader
import app.wave.android.ui.components.StatusTag
import app.wave.android.ui.components.formatCount
import app.wave.android.ui.components.glass
import app.wave.android.ui.components.openInTab
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val ADMIN_TABS = listOf("Overview", "Applications", "Users", "Music", "Reports", "Settings")

/** Runs an admin action and bumps [tick] so lists reload. */
private class AdminActions(val tick: () -> Unit, val toast: (String) -> Unit) {
    val app = WaveApp.instance
    suspend fun run(action: String, ok: String, build: JsonObjectBuilder.() -> Unit) {
        runCatching { app.api.call(action, buildJsonObject(build)) }
            .onSuccess { toast(ok); tick() }
            .onFailure { toast(it.message ?: "Failed") }
    }
}

@Composable
fun AdminScreen(bottomPadding: Dp) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val context = LocalContext.current
    val me by app.account.me.collectAsState()
    var tab by rememberSaveable { mutableStateOf("Overview") }
    var tick by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<String?>(null) }
    val actions = remember { AdminActions({ tick++ }, { toast = it }) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitleBar("Admin", nav.back)
        if (me?.is_admin != true) {
            EmptyState("Admins only", "This area is restricted.")
            return@Column
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ADMIN_TABS) { t -> Chip(t, tab == t) { tab = t } }
        }
        toast?.let { Text(it, color = Wave.Electric, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
        Spacer(Modifier.height(6.dp))
        when (tab) {
            "Overview" -> Overview(tick, bottomPadding) { if (BuildConfig.WAVE_SITE_URL.isNotBlank()) openInTab(context, BuildConfig.WAVE_SITE_URL + "/Admin") }
            "Applications" -> Applications(tick, actions, bottomPadding)
            "Users" -> Users(tick, actions, me?.is_owner == true, bottomPadding)
            "Music" -> Music(tick, actions, bottomPadding)
            "Reports" -> Reports(tick, actions, bottomPadding)
            "Settings" -> SettingsTab(actions, bottomPadding)
        }
    }
}

@Composable
private fun Overview(tick: Int, bottomPadding: Dp, openWeb: () -> Unit) {
    val app = WaveApp.instance
    val stats = rememberLoad(tick) { app.api.req<AdminStats>("adminStats") }
    LoadContent(stats) { s ->
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = bottomPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val rows = listOf(
                listOf("Users" to s.total_users, "Listeners" to s.listeners, "Musicians" to s.musicians),
                listOf("Pending apps" to s.pending_applications, "Open reports" to s.open_reports, "Suspended" to s.suspended),
                listOf("Tracks" to s.uploaded_tracks, "Public" to s.public_tracks, "Private" to s.private_tracks),
                listOf("Likes" to s.likes, "Follows" to s.follows, "Playlists" to s.playlists),
            )
            item {
                Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
                    Text(formatCount(s.plays), color = Wave.White, style = MaterialTheme.typography.displayMedium)
                    Text("total plays", color = Wave.Muted)
                }
            }
            items(rows) { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    r.forEach { (k, v) ->
                        Column(Modifier.weight(1f).glass(RoundedCornerShape(20.dp)).padding(14.dp)) {
                            Text(formatCount(v.toLong()), color = Wave.White, style = MaterialTheme.typography.titleLarge)
                            Text(k, color = Wave.Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            item {
                SectionHeader("Growth · 12 weeks", Modifier.padding(horizontal = 0.dp))
                Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
                    GrowthBars("New users", s.growth.map { it.users })
                    Spacer(Modifier.height(12.dp))
                    GrowthBars("New tracks", s.growth.map { it.tracks })
                    Spacer(Modifier.height(12.dp))
                    GrowthBars("Plays", s.growth.map { it.plays })
                }
            }
            item { PillButton("Full admin on the web (featuring, APK releases, logs)", openWeb, Modifier.fillMaxWidth(), primary = false, icon = Icons.Rounded.Language) }
        }
    }
}

@Composable
private fun GrowthBars(label: String, values: List<Int>) {
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Text("$label · ${values.sum()}", color = Wave.Muted, style = MaterialTheme.typography.labelMedium)
    Canvas(Modifier.fillMaxWidth().height(48.dp)) {
        if (values.isEmpty()) return@Canvas
        val gap = size.width * 0.02f
        val w = (size.width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, v ->
            val h = (size.height * v / max).coerceAtLeast(4f)
            drawRoundRect(Wave.Electric.copy(alpha = if (i == values.lastIndex) 1f else 0.5f), Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(w / 2, w / 2))
        }
    }
}

@Composable
private fun Applications(tick: Int, actions: AdminActions, bottomPadding: Dp) {
    val app = WaveApp.instance
    val scope = rememberCoroutineScope()
    var status by rememberSaveable { mutableStateOf("pending") }
    val list = rememberLoad(tick, status) { app.api.req<List<AdminApplication>>("adminApplications") { put("status", status) } }
    Column {
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("pending", "approved", "rejected").forEach { s -> Chip(s.replaceFirstChar { it.uppercase() }, status == s) { status = s } }
        }
        LoadContent(list) { apps ->
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (apps.isEmpty()) item { EmptyState("No $status applications", "") }
                items(apps, key = { it.id }) { a ->
                    var notes by remember(a.id) { mutableStateOf(a.admin_notes) }
                    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Artwork(a.profile?.avatar_url, a.user_id, Modifier.size(44.dp), CircleShape, icon = Icons.Rounded.Person)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(a.artist_name, color = Wave.White, style = MaterialTheme.typography.titleMedium)
                                Text("@${a.username} · ${a.email}", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (a.genre.isNotBlank()) Text("Genre: ${a.genre}", color = Wave.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                        if (a.bio.isNotBlank()) Text(a.bio, color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                        if (a.links.isNotBlank()) Text("Links: ${a.links}", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                        a.sample_url?.let { Text("Sample: $it", color = Wave.Electric, style = MaterialTheme.typography.bodySmall) }
                        if (a.message.isNotBlank()) Text("“${a.message}”", color = Wave.White, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(notes, { notes = it }, label = { Text("Internal notes") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), colors = waveFieldColors(), shape = RoundedCornerShape(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            if (a.status == "pending") {
                                PillButton("Approve", { scope.launch { actions.run("adminReviewApplication", "Approved ${a.artist_name}") { put("id", a.id); put("decision", "approve"); put("notes", notes) } } })
                                PillButton("Reject", { scope.launch { actions.run("adminReviewApplication", "Rejected") { put("id", a.id); put("decision", "reject"); put("notes", notes) } } }, primary = false)
                            } else {
                                PillButton("Save notes", { scope.launch { actions.run("adminNoteApplication", "Notes saved") { put("id", a.id); put("notes", notes) } } }, primary = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Users(tick: Int, actions: AdminActions, isOwner: Boolean, bottomPadding: Dp) {
    val app = WaveApp.instance
    val scope = rememberCoroutineScope()
    var q by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("") }
    val list = rememberLoad(tick, q, role) { app.api.req<List<Artist>>("adminUsers") { put("q", q); if (role.isNotBlank()) put("role", role) } }
    Column {
        OutlinedTextField(q, { q = it }, label = { Text("Search users") }, singleLine = true, modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
        Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("" to "All", "listener" to "Listeners", "musician" to "Musicians", "admin" to "Admins").forEach { (k, v) -> Chip(v, role == k) { role = k } }
        }
        LoadContent(list) { users ->
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (users.isEmpty()) item { EmptyState("No users found", "") }
                items(users, key = { it.id }) { u ->
                    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Artwork(u.avatar_url, u.id, Modifier.size(40.dp), CircleShape, icon = Icons.Rounded.Person)
                            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                Text(u.display_name, color = Wave.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${u.email} · ${if (u.is_owner) "owner" else u.wave_role}${if (u.account_status == "suspended") " · SUSPENDED" else ""}${if (u.musician_suspended) " · studio paused" else ""}",
                                    color = if (u.account_status == "suspended") Wave.Danger else Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            }
                        }
                        if (!u.is_owner) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (u.wave_role == "listener") TextButton(onClick = { scope.launch { actions.run("adminSetRole", "Promoted to Musician") { put("id", u.id); put("role", "musician") } } }) { Text("Make musician", color = Wave.Electric) }
                            if (u.wave_role == "musician") {
                                TextButton(onClick = { scope.launch { actions.run("adminSetRole", "Musician access revoked") { put("id", u.id); put("role", "listener") } } }) { Text("Revoke musician", color = Wave.Warning) }
                                TextButton(onClick = { scope.launch { actions.run("adminSetMusicianSuspended", "Updated") { put("id", u.id); put("suspended", !u.musician_suspended) } } }) { Text(if (u.musician_suspended) "Resume studio" else "Pause studio", color = Wave.Warning) }
                            }
                            if (isOwner && u.wave_role != "admin") TextButton(onClick = { scope.launch { actions.run("adminSetRole", "Made admin") { put("id", u.id); put("role", "admin") } } }) { Text("Make admin", color = Wave.Electric) }
                            if (isOwner && u.wave_role == "admin") TextButton(onClick = { scope.launch { actions.run("adminSetRole", "Admin removed") { put("id", u.id); put("role", "listener") } } }) { Text("Remove admin", color = Wave.Warning) }
                        }
                        if (!u.is_owner) TextButton(onClick = {
                            val suspend = u.account_status != "suspended"
                            scope.launch { actions.run("adminSetStatus", if (suspend) "Suspended" else "Reinstated") { put("id", u.id); put("status", if (suspend) "suspended" else "active") } }
                        }) { Text(if (u.account_status == "suspended") "Reinstate account" else "Suspend account", color = Wave.Danger) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Music(tick: Int, actions: AdminActions, bottomPadding: Dp) {
    val app = WaveApp.instance
    val scope = rememberCoroutineScope()
    var q by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("published") }
    val list = rememberLoad(tick, q, status) { app.api.req<List<Track>>("adminTracks") { put("q", q); if (status.isNotBlank()) put("status", status) } }
    Column {
        OutlinedTextField(q, { q = it }, label = { Text("Search tracks") }, singleLine = true, modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("published" to "Public", "private" to "Private", "draft" to "Drafts", "taken_down" to "Taken down", "" to "All")) { (k, v) -> Chip(v, status == k) { status = k } }
        }
        LoadContent(list) { tracks ->
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tracks.isEmpty()) item { EmptyState("No tracks", "") }
                items(tracks, key = { it.id }) { t ->
                    Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(t.artwork_url, t.id, Modifier.size(48.dp), RoundedCornerShape(12.dp))
                        Column(Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(t.title, color = Wave.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${t.artist_name} · ${formatCount(t.play_count)} plays", color = Wave.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            t.status?.let { StatusTag(it) }
                        }
                        if (t.status == "taken_down") TextButton(onClick = { scope.launch { actions.run("adminSetTrackStatus", "Restored") { put("id", t.id); put("status", "published") } } }) { Text("Restore", color = Wave.Electric) }
                        else TextButton(onClick = { scope.launch { actions.run("adminSetTrackStatus", "Taken down") { put("id", t.id); put("status", "taken_down"); put("reason", "Admin action") } } }) { Text("Take down", color = Wave.Danger) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Reports(tick: Int, actions: AdminActions, bottomPadding: Dp) {
    val app = WaveApp.instance
    val scope = rememberCoroutineScope()
    var status by rememberSaveable { mutableStateOf("open") }
    val list = rememberLoad(tick, status) { app.api.req<List<AdminReport>>("adminReports") { put("status", status) } }
    Column {
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("open", "investigating", "resolved", "dismissed").forEach { s -> Chip(s.replaceFirstChar { it.uppercase() }, status == s) { status = s } }
        }
        LoadContent(list) { reports ->
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (reports.isEmpty()) item { EmptyState("No $status reports", "") }
                items(reports, key = { it.id }) { r ->
                    var notes by remember(r.id) { mutableStateOf(r.admin_notes) }
                    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
                        Text("${r.reason.replace('_', ' ').uppercase()} · ${r.target_type} ${r.target_id.take(8)}…", color = Wave.Warning, style = MaterialTheme.typography.labelLarge)
                        if (r.details.isNotBlank()) Text(r.details, color = Wave.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                        r.contact_email?.let { Text("Contact: $it", color = Wave.Muted, style = MaterialTheme.typography.bodySmall) }
                        OutlinedTextField(notes, { notes = it }, label = { Text("Internal notes") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), colors = waveFieldColors(), shape = RoundedCornerShape(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (r.target_type == "track" && r.status != "resolved") TextButton(onClick = {
                                scope.launch { actions.run("adminUpdateReport", "Track taken down while investigating") { put("id", r.id); put("status", "investigating"); put("notes", notes); put("takedown", true) } }
                            }) { Text("Take down & investigate", color = Wave.Danger) }
                            TextButton(onClick = { scope.launch { actions.run("adminUpdateReport", "Resolved") { put("id", r.id); put("status", "resolved"); put("notes", notes) } } }) { Text("Resolve", color = Wave.Electric) }
                            TextButton(onClick = { scope.launch { actions.run("adminUpdateReport", "Dismissed") { put("id", r.id); put("status", "dismissed"); put("notes", notes) } } }) { Text("Dismiss", color = Wave.Muted) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(actions: AdminActions, bottomPadding: Dp) {
    val app = WaveApp.instance
    val scope = rememberCoroutineScope()
    val s = rememberLoad("settings") { app.api.req<Settings>("adminSettings") }
    LoadContent(s) { cur ->
        var announcement by remember { mutableStateOf(cur.announcement) }
        var uploads by remember { mutableStateOf(cur.uploads_enabled) }
        var apps by remember { mutableStateOf(cur.applications_open) }
        var spotify by remember { mutableStateOf(cur.spotify_links_enabled) }
        var maxMb by remember { mutableStateOf(cur.max_upload_mb.toString()) }
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = bottomPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { OutlinedTextField(announcement, { announcement = it }, label = { Text("Announcement (shown on Home)") }, minLines = 2, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp)) }
            item { Toggle("Uploads enabled", uploads) { uploads = it } }
            item { Toggle("Musician applications open", apps) { apps = it } }
            item { Toggle("Spotify link-outs", spotify) { spotify = it } }
            item { OutlinedTextField(maxMb, { maxMb = it.filter(Char::isDigit).take(3) }, label = { Text("Max MP3 size (MB)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp)) }
            item {
                PillButton("Save settings", {
                    scope.launch {
                        actions.run("adminUpdateSettings", "Settings saved") {
                            put("announcement", announcement); put("uploads_enabled", uploads); put("applications_open", apps)
                            put("spotify_links_enabled", spotify); put("max_upload_mb", maxMb.toIntOrNull() ?: 50)
                        }
                    }
                }, Modifier.fillMaxWidth())
            }
            item { Text("APK releases, homepage curation and policies are managed in the web admin.", color = Wave.Muted, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Wave.White, modifier = Modifier.weight(1f))
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Wave.Electric, checkedThumbColor = Wave.Ink))
    }
}
