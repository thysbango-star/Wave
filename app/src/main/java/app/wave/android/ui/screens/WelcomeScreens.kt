package app.wave.android.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.wave.android.BuildConfig
import app.wave.android.WaveApp
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.PillButton
import app.wave.android.ui.components.WaveLoader
import app.wave.android.ui.components.WaveMark
import app.wave.android.ui.theme.waveBackground
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.launch
import kotlin.math.sin

/** First-run welcome. Every option is honest: sign-in happens on Wave's own (Base44) login page. */
@Composable
fun WelcomeScreen(onSignIn: () -> Unit, onBrowse: () -> Unit) {
    val t by rememberInfiniteTransition(label = "welcome").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(5200), RepeatMode.Restart), label = "w",
    )
    Box(Modifier.fillMaxSize().waveBackground()) {
        // giant glowing logo pills, tilted like sound waves rolling in
        Canvas(Modifier.fillMaxWidth().height(460.dp)) {
            val u = size.width * 0.34f
            val heights = floatArrayOf(1.73f, 1f, 2.81f, 3.62f)
            rotate(-58f, Offset(size.width * 0.55f, size.height * 0.42f)) {
                for (i in 0 until 4) {
                    val wobble = 1f + 0.05f * sin(t + i * 0.9f)
                    val h = heights[i] * u * 0.55f * wobble
                    val x = size.width * 0.55f - 2.2f * u * 0.55f + i * u * 0.62f
                    val top = size.height * 0.42f - h / 2f
                    val w = u * 0.52f
                    drawRoundRect(
                        Brush.verticalGradient(listOf(Wave.Electric.copy(alpha = 0.95f), Wave.ElectricDeep.copy(alpha = 0.55f)), startY = top, endY = top + h),
                        Offset(x, top), Size(w, h), CornerRadius(w / 2, w / 2),
                    )
                    drawRoundRect(Wave.Electric.copy(alpha = 0.10f), Offset(x - w * 0.25f, top - w * 0.25f), Size(w * 1.5f, h + w * 0.5f), CornerRadius(w, w))
                }
            }
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Wave.Forest900), startY = size.height * 0.55f, endY = size.height))
        }
        Column(Modifier.fillMaxSize().navigationBarsPadding().padding(24.dp)) {
            Spacer(Modifier.weight(1f))
            WaveMark(unit = 16.dp)
            Spacer(Modifier.height(18.dp))
            Text(
                buildAnnotatedString {
                    append("Independent music\nlives on ")
                    withStyle(SpanStyle(color = Wave.Electric)) { append("Wave") }
                },
                color = Wave.White, style = MaterialTheme.typography.displayMedium,
            )
            Spacer(Modifier.height(10.dp))
            Text("Discover new musicians, build playlists and listen anywhere — in this app or on the web.", color = Wave.Muted, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(28.dp))
            if (WaveApp.instance.api.isConfigured) {
                PillButton("Create a free account", onSignIn, Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                PillButton("Log in", onSignIn, Modifier.fillMaxWidth(), primary = false)
            } else {
                // Until Wave's website is live, Spotify is the login.
                val busy by WaveApp.instance.spotify.loginBusy.collectAsState()
                val err by WaveApp.instance.spotify.loginError.collectAsState()
                PillButton(if (busy) "Signing in with Spotify…" else "Continue with Spotify", onSignIn, Modifier.fillMaxWidth(), loading = busy, enabled = !busy)
                err?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = Wave.Danger, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Browse first",
                color = Wave.White, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onBrowse).padding(14.dp),
            )
        }
    }
}

/**
 * Fallback sign-in inside the app (email + password). Google sign-in isn't
 * allowed inside embedded web views, so the primary path is the browser tab.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SignInWebScreen() {
    val app = WaveApp.instance
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val site = BuildConfig.WAVE_SITE_URL
    var tried by remember { mutableStateOf(setOf<String>()) }

    fun tryToken(token: String?) {
        val tok = token?.trim()?.trim('"')
        if (tok.isNullOrBlank() || tok == "null" || tok in tried || busy) return
        tried = tried + tok
        busy = true
        scope.launch {
            app.account.signInWithToken(tok)
                .onSuccess { nav.back() }
                .onFailure { error = it.message; busy = false }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitleBar("Sign in to Wave", nav.back)
        if (site.isBlank()) {
            Text("This build isn't connected to the Wave website yet (WAVE_SITE_URL is missing).", color = Wave.Muted, modifier = Modifier.padding(20.dp))
            return@Column
        }
        error?.let { Text(it, color = Wave.Danger, modifier = Modifier.padding(horizontal = 20.dp)) }
        Box(Modifier.weight(1f)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        CookieManager.getInstance().setAcceptCookie(true)
                        setBackgroundColor(0xFFFFFFFF.toInt())
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val u = request.url
                                if (u.scheme == "wave") { tryToken(u.getQueryParameter("token") ?: u.getQueryParameter("access_token")); return true }
                                u.getQueryParameter("access_token")?.let { tryToken(it) }
                                return false
                            }
                            override fun onPageFinished(view: WebView, url: String) {
                                Uri.parse(url).getQueryParameter("access_token")?.let { tryToken(it) }
                                view.evaluateJavascript(
                                    "(function(){try{var t=localStorage.getItem('base44_access_token')||localStorage.getItem('access_token');" +
                                        "if(!t){for(var i=0;i<localStorage.length;i++){var k=localStorage.key(i);if(/access_token/i.test(k)){t=localStorage.getItem(k);break;}}}" +
                                        "return t||'';}catch(e){return '';}})()",
                                ) { tryToken(it) }
                            }
                        }
                        loadUrl("$site/AppAuth")
                    }
                },
            )
            if (busy) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { WaveLoader() }
        }
    }
}
