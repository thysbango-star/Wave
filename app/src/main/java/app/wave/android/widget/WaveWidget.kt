package app.wave.android.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.action.actionStartActivity
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.wave.android.MainActivity
import app.wave.android.R
import app.wave.android.WaveApp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What's playing right now, from Wave's player or from Spotify, saved for the widget. */
data class NowPlaying(val title: String, val artist: String, val art: String?, val playing: Boolean, val spotify: Boolean, val progress: Float) {
    companion object {
        val EMPTY = NowPlaying("", "", null, false, false, 0f)

        fun now(): NowPlaying {
            val app = WaveApp.instance
            val s = app.spotifyPlayer.state.value
            val w = app.player.state.value
            val t = s.track
            return when {
                t != null && s.active && (s.playing || !w.isPlaying) -> NowPlaying(t.name, s.artist, s.artUrl, s.playing, true, s.progress)
                w.current != null -> w.current!!.let { NowPlaying(it.title, it.artist_name, it.artwork_url, w.isPlaying, false, w.progress) }
                else -> EMPTY
            }
        }
    }
}

/**
 * The Wave widget: dark glass, the artwork, the song and artist, a thin progress line, and previous, play/pause and
 * next. Small sizes keep the artwork and the play button; it follows whatever Wave is playing, Spotify included.
 */
class WaveWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val np = withContext(Dispatchers.Main) { runCatching { NowPlaying.now() }.getOrDefault(NowPlaying.EMPTY) }
        val art = np.art?.let { loadArt(context, it) }
        provideContent { Content(np, art) }
    }

    private suspend fun loadArt(context: Context, url: String): Bitmap? = runCatching {
        val r = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(256).allowHardware(false).build())
        ((r as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
    }.getOrNull()

    @Composable
    private fun Content(np: NowPlaying, art: Bitmap?) {
        val wide = LocalSize.current.width >= 220.dp
        val white = ColorProvider(Color.White)
        val muted = ColorProvider(Color(0xFFA7ACBA))
        Box(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.wave_widget_bg)).cornerRadius(28.dp)
            .clickable(actionStartActivity<MainActivity>()).padding(14.dp)) {
            if (wide) Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Art(art, 60)
                    Column(GlanceModifier.defaultWeight().padding(start = 12.dp)) {
                        Text(np.title.ifBlank { "Nothing playing" }, maxLines = 1, style = TextStyle(color = white, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                        Text(if (np.title.isBlank()) "Open Wave to play something" else np.artist + if (np.spotify) " · Spotify" else "",
                            maxLines = 1, style = TextStyle(color = muted, fontSize = 12.sp))
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                LinearProgressIndicator(progress = np.progress, modifier = GlanceModifier.fillMaxWidth().height(3.dp),
                    color = ColorProvider(Color(0xFF5C93FF)), backgroundColor = ColorProvider(Color(0x24FFFFFF)))
                Spacer(GlanceModifier.height(10.dp))
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                    Key(R.drawable.ic_w_prev, "Previous", 40, false, actionRunCallback<PrevAction>())
                    Spacer(GlanceModifier.width(14.dp))
                    Key(if (np.playing) R.drawable.ic_w_pause else R.drawable.ic_w_play, if (np.playing) "Pause" else "Play", 48, true, actionRunCallback<ToggleAction>())
                    Spacer(GlanceModifier.width(14.dp))
                    Key(R.drawable.ic_w_next, "Next", 40, false, actionRunCallback<NextAction>())
                }
            } else Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) { Art(art, 64) }
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(np.title.ifBlank { "Wave" }, maxLines = 1, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = white, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                    Key(if (np.playing) R.drawable.ic_w_pause else R.drawable.ic_w_play, if (np.playing) "Pause" else "Play", 36, true, actionRunCallback<ToggleAction>())
                }
            }
        }
    }

    @Composable
    private fun Art(art: Bitmap?, size: Int) {
        if (art != null) Image(ImageProvider(art), null, GlanceModifier.size(size.dp).cornerRadius(16.dp))
        else Box(GlanceModifier.size(size.dp).background(ImageProvider(R.drawable.wave_widget_art_bg)).cornerRadius(16.dp), contentAlignment = Alignment.Center) {
            Image(ImageProvider(R.drawable.ic_w_note), null, GlanceModifier.size((size / 2.6).toInt().dp))
        }
    }

    @Composable
    private fun Key(icon: Int, label: String, size: Int, primary: Boolean, action: androidx.glance.action.Action) {
        Box(GlanceModifier.size(size.dp).background(ImageProvider(if (primary) R.drawable.wave_widget_play_bg else R.drawable.wave_widget_key_bg)).cornerRadius((size / 2).dp)
            .clickable(action), contentAlignment = Alignment.Center) {
            Image(ImageProvider(icon), label, GlanceModifier.size((size * 0.5).toInt().dp))
        }
    }

    companion object {
        private val SMALL = DpSize(110.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)

        /** Redraws every Wave widget; called when the song or play state changes. */
        suspend fun refresh(context: Context) = runCatching { WaveWidget().updateAll(context) }
    }
}

class WaveWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WaveWidget()
}

private suspend fun onMain(f: () -> Unit) = withContext(Dispatchers.Main) { runCatching { f() } }
private fun useSpotify() = NowPlaying.now().spotify

class ToggleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        onMain { val app = WaveApp.instance; if (useSpotify()) app.spotifyPlayer.toggle() else app.player.toggle() }
        WaveWidget.refresh(context)
    }
}

class NextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        onMain { val app = WaveApp.instance; if (useSpotify()) app.spotifyPlayer.next() else app.player.next() }
    }
}

class PrevAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        onMain { val app = WaveApp.instance; if (useSpotify()) app.spotifyPlayer.previous() else app.player.previous() }
    }
}
