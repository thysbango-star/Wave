package app.wave.android.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wave.android.BuildConfig
import app.wave.android.WaveApp
import app.wave.android.data.Media
import app.wave.android.ui.components.Artwork
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.MusicianBadge
import app.wave.android.ui.components.PillButton
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.components.WaveMark
import app.wave.android.ui.components.formatCount
import app.wave.android.ui.components.glass
import app.wave.android.ui.components.openInTab
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
fun ScreenTitleBar(title: String, onBack: () -> Unit) {
    Row(Modifier.statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Wave.White) }
        Text(title, color = Wave.White, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, subtitle: String? = null, tint: androidx.compose.ui.graphics.Color = Wave.White, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint)
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(title, color = tint, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) Text(subtitle, color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Wave.Faint)
    }
}

@Composable
fun ProfileScreen(bottomPadding: Dp) {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val context = LocalContext.current
    val me by app.account.me.collectAsState()
    val loading by app.account.loading.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottomPadding)) {
        val m = me
        if (m == null && !app.api.isConfigured) {
            SpotifyAccount()
            AboutFooter()
            return@Column
        }
        if (m == null) {
            Column(Modifier.statusBarsPadding().padding(24.dp)) {
                Spacer(Modifier.height(24.dp))
                WaveMark(unit = 22.dp)
                Spacer(Modifier.height(28.dp))
                Text("Your music,\non every screen.", color = Wave.White, style = MaterialTheme.typography.displayMedium)
                Spacer(Modifier.height(10.dp))
                Text("One Wave account works in this app and on the Wave website — same playlists, likes and follows.", color = Wave.Muted, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(28.dp))
                PillButton(if (loading) "Signing in…" else "Sign in or create account", nav.signIn, Modifier.fillMaxWidth(), loading = loading)
                Spacer(Modifier.height(10.dp))
                PillButton("Having trouble? Sign in inside the app", { nav.route("signin") }, Modifier.fillMaxWidth(), primary = false)
            }
            MenuRow(Icons.Rounded.Language, "Wave on the web", "Open the Wave website") { if (BuildConfig.WAVE_SITE_URL.isNotBlank()) openInTab(context, BuildConfig.WAVE_SITE_URL) }
            AboutFooter()
            return@Column
        }

        // header
        Box(Modifier.fillMaxWidth()) {
            Artwork(m.banner_url, m.id + "banner", Modifier.fillMaxWidth().height(200.dp), RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            Box(Modifier.fillMaxWidth().height(200.dp).background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, Wave.Forest800))))
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 0.dp)) {
                Artwork(m.avatar_url, m.id, Modifier.size(96.dp), CircleShape, icon = Icons.Rounded.Person)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.display_name, color = Wave.White, style = MaterialTheme.typography.headlineMedium)
                    Text("@${m.username}", color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (m.is_musician) MusicianBadge()
                Text(m.roleLabel, color = if (m.is_admin) Wave.Electric else Wave.Muted, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            Text("${formatCount(m.follower_count)} followers · ${formatCount(m.following_count)} following", color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
            if (m.bio.isNotBlank()) { Spacer(Modifier.height(8.dp)); Text(m.bio, color = Wave.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Edit profile", { nav.route("editprofile") }, primary = false, icon = Icons.Rounded.Edit)
                PillButton("Public profile", { nav.artist(m.id) }, primary = false)
            }
        }

        if (m.suspended) {
            Row(Modifier.padding(20.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Wave.Danger.copy(alpha = 0.15f)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Warning, null, tint = Wave.Danger)
                Spacer(Modifier.width(12.dp))
                Text("Your account is suspended. You can still listen, but changes are disabled. Contact the Wave team if you think this is a mistake.", color = Wave.White, style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(Modifier.height(20.dp))
        // musician status card
        val card = Modifier.padding(horizontal = 20.dp).fillMaxWidth().glass(RoundedCornerShape(24.dp))
        when {
            m.can_publish -> Column(card.clickable { nav.route("studio") }.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.MusicNote, null, tint = Wave.Electric)
                    Spacer(Modifier.width(10.dp))
                    Text("Musician Studio", color = Wave.White, style = MaterialTheme.typography.titleLarge)
                }
                Text("Upload music, manage releases and see your stats.", color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
            }
            m.musician_suspended -> Text("Your Musician privileges are paused by Wave moderation.", color = Wave.Warning, modifier = card.padding(20.dp))
            m.application?.status == "pending" -> Row(card.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.HourglassTop, null, tint = Wave.Warning)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Application under review", color = Wave.White, style = MaterialTheme.typography.titleMedium)
                    Text("We'll unlock Musician Studio for “${m.application?.artist_name.orEmpty()}” once an admin approves it.", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
            else -> Column(card.clickable { nav.route("apply") }.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Verified, null, tint = Wave.Electric)
                    Spacer(Modifier.width(10.dp))
                    Text("Become a Wave Musician", color = Wave.White, style = MaterialTheme.typography.titleLarge)
                }
                if (m.application?.status == "rejected") {
                    Text("Your last application wasn't approved." + (m.application?.decision_note?.takeIf { it.isNotBlank() }?.let { " Note: $it" } ?: "") + " You can apply again.", color = Wave.Warning, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("Publish your music to Wave, build an audience and get a Musician badge.", color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        MenuRow(Icons.Rounded.Search, "Audius", "Free music from independent artists") { nav.route("audius") }
        if (app.spotify.isConfigured) MenuRow(Icons.Rounded.Link, "Spotify", if (app.spotify.connected.collectAsState().value) "Connected · search, Liked Songs, playlists" else "Connect your Spotify account") { nav.route("spotify") }
        if (m.is_admin) MenuRow(Icons.Rounded.AdminPanelSettings, "Admin dashboard", "Approvals, moderation, analytics", tint = Wave.Electric) { nav.route("admin") }
        MenuRow(Icons.Rounded.Language, "Wave on the web", "Full admin, Studio and settings in your browser") { if (BuildConfig.WAVE_SITE_URL.isNotBlank()) openInTab(context, BuildConfig.WAVE_SITE_URL) }
        MenuRow(Icons.Rounded.Gavel, "Copyright & reporting", "How Wave handles rights and reports") { if (BuildConfig.WAVE_SITE_URL.isNotBlank()) openInTab(context, BuildConfig.WAVE_SITE_URL + "/Copyright") }
        MenuRow(Icons.Rounded.Logout, "Sign out", tint = Wave.Muted) { app.player.clear(); app.account.signOut() }
        AboutFooter()
    }
}

@Composable
private fun AboutFooter() {
    Text(
        "Wave for Android ${BuildConfig.VERSION_NAME} · Music app since 2026",
        color = Wave.Faint, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.padding(20.dp),
    )
}

// ── edit profile ───────────────────────────────────────────────────────────
@Composable
fun EditProfileScreen() {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = app.account.me.collectAsState().value ?: return
    var displayName by remember { mutableStateOf(me.display_name) }
    var username by remember { mutableStateOf(me.username) }
    var bio by remember { mutableStateOf(me.bio) }
    var genre by remember { mutableStateOf(me.genre ?: "") }
    var favPublic by remember { mutableStateOf(me.favourites_public) }
    var avatar by remember { mutableStateOf(me.avatar_url) }
    var banner by remember { mutableStateOf(me.banner_url) }
    var uploading by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun uploadImage(uri: Uri, kind: String) {
        uploading = kind
        error = null
        scope.launch {
            runCatching {
                val (bytes, _) = withContext(Dispatchers.Default) { Media.prepareImage(context, uri, square = kind == "avatar", maxPx = if (kind == "banner") 2000 else 1000) }
                app.api.upload(kind, "$kind.jpg", "image/jpeg", bytes) { progress = it }.await().file_ref
            }.onSuccess { if (kind == "avatar") avatar = it else banner = it }
                .onFailure { error = it.message }
            uploading = null
        }
    }
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> uploadImage(u, "avatar") } }
    val pickBanner = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> uploadImage(u, "banner") } }
    val imagesOnly = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitleBar("Edit profile", nav.back)
        Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(150.dp).clip(RoundedCornerShape(24.dp)).clickable { pickBanner.launch(imagesOnly) }) {
            Artwork(banner, me.id + "banner", Modifier.fillMaxSize(), RoundedCornerShape(24.dp))
            Text(if (uploading == "banner") "Uploading ${(progress * 100).toInt()}%" else "Change banner", color = Wave.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).clip(RoundedCornerShape(50)).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f)).padding(horizontal = 12.dp, vertical = 6.dp))
        }
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(avatar, me.id, Modifier.size(84.dp).clickable { pickAvatar.launch(imagesOnly) }, CircleShape, icon = Icons.Rounded.Person)
            Spacer(Modifier.width(14.dp))
            PillButton(if (uploading == "avatar") "Uploading ${(progress * 100).toInt()}%" else "Change photo", { pickAvatar.launch(imagesOnly) }, primary = false, enabled = uploading == null)
        }
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(displayName, { displayName = it }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
            OutlinedTextField(username, { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' } }, label = { Text("Username") }, prefix = { Text("@", color = Wave.Muted) }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
            OutlinedTextField(bio, { bio = it.take(1000) }, label = { Text("Bio") }, minLines = 3, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
            OutlinedTextField(genre, { genre = it }, label = { Text("Genre (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Show my favourites publicly", color = Wave.White)
                    Text("Your liked songs appear on your public profile.", color = Wave.Muted, style = MaterialTheme.typography.bodySmall)
                }
                Switch(favPublic, { favPublic = it }, colors = SwitchDefaults.colors(checkedTrackColor = Wave.Electric, checkedThumbColor = Wave.Ink))
            }
            error?.let { Text(it, color = Wave.Danger) }
            PillButton("Save", {
                busy = true; error = null
                scope.launch {
                    runCatching {
                        app.api.call("updateProfile", buildJsonObject {
                            put("display_name", displayName); put("username", username); put("bio", bio); put("genre", genre)
                            put("favourites_public", favPublic); put("avatar_url", avatar ?: ""); put("banner_url", banner ?: "")
                        })
                        app.api.me()
                    }.onSuccess { app.account.update(it); app.account.changed(); nav.back() }
                        .onFailure { error = it.message }
                    busy = false
                }
            }, Modifier.fillMaxWidth(), loading = busy, enabled = uploading == null)
            Spacer(Modifier.height(40.dp))
        }
    }
}

// ── musician application ──────────────────────────────────────────────────
@Composable
fun ApplyMusicianScreen() {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val me = app.account.me.collectAsState().value
    var artistName by remember { mutableStateOf(me?.display_name ?: "") }
    var genre by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var links by remember { mutableStateOf("") }
    var sample by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var ack by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitleBar("Become a Wave Musician", nav.back)
        if (done) {
            Column(Modifier.padding(24.dp)) {
                Icon(Icons.Rounded.HourglassTop, null, tint = Wave.Electric, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(16.dp))
                Text("Application sent", color = Wave.White, style = MaterialTheme.typography.headlineMedium)
                Text("A Wave admin will review it. When it's approved, Musician Studio unlocks on your profile — here and on the website.", color = Wave.Muted, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(24.dp))
                PillButton("Back to profile", nav.back)
            }
            return@Column
        }
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Tell us about your music. Approved musicians can upload MP3s, publish releases and get the Musician badge.", color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(artistName, { artistName = it }, label = { Text("Artist name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
            OutlinedTextField(genre, { genre = it }, label = { Text("Main genre") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
            OutlinedTextField(bio, { bio = it }, label = { Text("Artist bio") }, minLines = 3, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
            OutlinedTextField(links, { links = it }, label = { Text("Links (socials, website, other platforms)") }, minLines = 2, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
            OutlinedTextField(sample, { sample = it }, label = { Text("Link to a sample of your music (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
            OutlinedTextField(message, { message = it }, label = { Text("Anything else for the Wave team?") }, minLines = 2, modifier = Modifier.fillMaxWidth(), colors = waveFieldColors(), shape = RoundedCornerShape(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(ack, { ack = it }, colors = CheckboxDefaults.colors(checkedColor = Wave.Electric, checkmarkColor = Wave.Ink))
                Text("I'll only upload music I own or have permission to distribute.", color = Wave.White, style = MaterialTheme.typography.bodyMedium)
            }
            error?.let { Text(it, color = Wave.Danger) }
            PillButton("Submit application", {
                busy = true; error = null
                scope.launch {
                    runCatching {
                        app.api.call("applyMusician", buildJsonObject {
                            put("artist_name", artistName); put("genre", genre); put("bio", bio); put("links", links)
                            put("sample_url", sample); put("message", message); put("rights_ack", ack)
                        })
                    }.onSuccess { done = true; app.account.refresh() }.onFailure { error = it.message }
                    busy = false
                }
            }, Modifier.fillMaxWidth(), enabled = artistName.isNotBlank() && ack, loading = busy)
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** Until Wave's website is live, your Spotify account is your Wave login. */
@Composable
private fun SpotifyAccount() {
    val app = WaveApp.instance
    val sp = app.spotify
    val nav = LocalNav.current
    val connected by sp.connected.collectAsState()
    val user = rememberLoad("sp-account", connected) { if (connected) runCatching { sp.me() }.getOrNull() else null }
    Column(Modifier.statusBarsPadding().padding(24.dp)) {
        Spacer(Modifier.height(16.dp))
        if (!connected) {
            WaveMark(unit = 22.dp)
            Spacer(Modifier.height(28.dp))
            Text("Sign in with Spotify", color = Wave.White, style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(10.dp))
            Text("Use your Spotify account to sign in to Wave and play your Spotify music here.", color = Wave.Muted, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(28.dp))
            val busy by sp.loginBusy.collectAsState()
            val err by sp.loginError.collectAsState()
            PillButton(if (busy) "Signing in with Spotify…" else "Continue with Spotify", nav.signIn, Modifier.fillMaxWidth(), loading = busy, enabled = !busy)
            err?.let { Spacer(Modifier.height(10.dp)); Text(it, color = Wave.Danger, style = MaterialTheme.typography.bodySmall) }
            return@Column
        }
        val u = user.value
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(u?.images?.firstOrNull()?.url, u?.id ?: "spotify-me", Modifier.size(84.dp), CircleShape, icon = Icons.Rounded.Person)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(u?.display_name ?: "Spotify listener", color = Wave.White, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                Text("Signed in with Spotify", color = Wave.Muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (!sp.canControl) { Spacer(Modifier.height(16.dp)); SpotifyReconnectCard() }
    }
    MenuRow(Icons.Rounded.MusicNote, "Your Spotify library", "Liked Songs, playlists and search") { nav.route("spotify") }
    MenuRow(Icons.Rounded.Logout, "Sign out", "Disconnects Spotify from Wave") { app.spotifyPlayer.clear(); sp.disconnect() }
}
