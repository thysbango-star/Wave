package app.wave.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.wave.android.WaveApp
import app.wave.android.data.SpTrack
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.MediaCard
import app.wave.android.ui.components.PillButton
import app.wave.android.ui.components.SectionHeader
import app.wave.android.ui.components.WaveMark
import app.wave.android.ui.components.openInTab
import app.wave.android.ui.components.rememberLoad
import app.wave.android.ui.theme.Wave

/** Spotify, first thing on Home: connect card, or your recently played, Liked Songs and playlists. */
@Composable
fun SpotifyHomeSection() {
    val app = WaveApp.instance
    val sp = app.spotify
    if (!sp.isConfigured) return
    val connected by sp.connected.collectAsState()
    val nav = LocalNav.current
    val context = LocalContext.current
    val player = app.spotifyPlayer

    if (!connected) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Wave.Electric).padding(22.dp)) {
            Row {
                WaveMark(unit = 7.dp, pill = Wave.Ink, ink = Wave.Electric, dot = Wave.Ink)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.padding(top = 8.dp).size(10.dp).clip(CircleShape).background(Color(0xFF1ED760)))
            }
            Spacer(Modifier.height(14.dp))
            Text("Bring your Spotify into Wave", color = Wave.Ink, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(6.dp))
            Text("Play your Liked Songs, playlists and anything on Spotify right here, with your Premium account.",
                color = Wave.Ink.copy(alpha = .85f), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            PillButton("Connect Spotify", { openInTab(context, sp.beginLogin().toString()) }, Modifier.fillMaxWidth(), primary = false)
        }
        return
    }
    Column { SpotifyLibrary() }
}

@Composable
private fun SpotifyLibrary() {
    val app = WaveApp.instance
    val sp = app.spotify
    val nav = LocalNav.current
    val player = app.spotifyPlayer
    if (!sp.canControl) { SpotifyReconnectCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }

    val recent = rememberLoad("home-sp-recent") { runCatching { sp.recentlyPlayed(20) }.getOrDefault(emptyList()) }
    val liked = rememberLoad("home-sp-liked") { runCatching { sp.savedTracks(limit = 20).items.filterNotNull().mapNotNull { it.track } }.getOrDefault(emptyList()) }
    val lists = rememberLoad("home-sp-lists") { runCatching { sp.myPlaylists(limit = 20).items.filterNotNull() }.getOrDefault(emptyList()) }

    recent.value?.takeIf { it.isNotEmpty() }?.let { tracks ->
        SectionHeader("Recently played on Spotify")
        SpTrackCarousel(tracks) { i -> player.play(tracks, i) }
    }
    liked.value?.takeIf { it.isNotEmpty() }?.let { tracks ->
        SectionHeader("Your Liked Songs", action = "See all", onAction = { nav.route("spotify/liked") })
        SpTrackCarousel(tracks) { i -> player.play(tracks, i) }
    }
    lists.value?.takeIf { it.isNotEmpty() }?.let { pls ->
        SectionHeader("Your Spotify playlists", action = "See all", onAction = { nav.route("spotify/playlists") })
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(pls.size) { i ->
                val p = pls[i]
                MediaCard(p.name, "${p.count} songs", p.images?.firstOrNull()?.url, p.id, onClick = {
                    p.uri?.let { u -> player.play(listOf(SpTrack(uri = u)), 0, u) }
                })
            }
        }
    }
    if (recent.value?.isEmpty() == true && liked.value?.isEmpty() == true && lists.value?.isEmpty() == true) {
        SectionHeader("Spotify", action = "Open", onAction = { nav.route("spotify") })
    }
}

@Composable
private fun SpTrackCarousel(tracks: List<SpTrack>, onPlay: (Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(tracks.size) { i ->
            val t = tracks[i]
            MediaCard(t.name, t.artists.joinToString(", ") { it.name }, t.album?.images?.firstOrNull()?.url, t.id ?: t.name, onClick = { onPlay(i) })
        }
    }
}
