package app.wave.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import app.wave.android.ui.components.frosted
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.wave.android.data.Track
import app.wave.android.ui.components.LocalNav
import app.wave.android.ui.components.Nav
import app.wave.android.ui.components.openInTab
import app.wave.android.ui.intro.IntroAnimation
import app.wave.android.ui.screens.AdminScreen
import app.wave.android.ui.screens.AlbumScreen
import app.wave.android.ui.screens.ApplyMusicianScreen
import app.wave.android.ui.screens.ArtistScreen
import app.wave.android.ui.screens.AudiusScreen
import app.wave.android.ui.screens.EditProfileScreen
import app.wave.android.ui.screens.FullPlayer
import app.wave.android.ui.screens.GenreScreen
import app.wave.android.ui.screens.HomeScreen
import app.wave.android.ui.screens.LibraryScreen
import app.wave.android.ui.screens.MiniPlayer
import app.wave.android.ui.screens.PlaylistScreen
import app.wave.android.ui.screens.ProfileScreen
import app.wave.android.ui.screens.SearchScreen
import app.wave.android.ui.screens.SignInWebScreen
import app.wave.android.ui.screens.SpotifyScreen
import app.wave.android.ui.screens.StudioScreen
import app.wave.android.ui.screens.TrackActionsSheet
import app.wave.android.ui.screens.SpotifyFullPlayer
import app.wave.android.ui.screens.SpotifyMiniPlayer
import app.wave.android.ui.screens.TrackScreen
import app.wave.android.ui.screens.UploadScreen
import app.wave.android.ui.screens.WelcomeScreen
import app.wave.android.ui.theme.Wave
import app.wave.android.ui.theme.WaveTheme
import app.wave.android.ui.theme.waveBackground
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        handleIntent(intent)
        setContent { WaveTheme { WaveRoot() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data: Uri = intent?.data ?: return
        val sp = WaveApp.instance.spotify
        if (sp.isReturnLink(data)) return
        if (sp.isCallback(data)) { sp.incoming.value = data; return }
        if (data.scheme == "wave" && data.host == "auth") {
            val token = data.getQueryParameter("token") ?: data.getQueryParameter("access_token")
            if (!token.isNullOrBlank()) pendingToken.value = token
        }
    }

    companion object {
        /** Token handed back by the website's AppAuth page via wave://auth?token=… */
        val pendingToken = MutableStateFlow<String?>(null)
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val TABS = listOf(
    Tab("home", "Home", Icons.Rounded.Home),
    Tab("search", "Search", Icons.Rounded.Search),
    Tab("library", "Library", Icons.Rounded.LibraryMusic),
    Tab("profile", "Profile", Icons.Rounded.Person),
)
private val NO_CHROME = setOf("signin", "upload/{id}")

@Composable
fun WaveRoot() {
    val app = WaveApp.instance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val playerState by app.player.state.collectAsState()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    var showIntro by rememberSaveable { mutableStateOf(true) }
    var revealed by rememberSaveable { mutableStateOf(false) }
    var showWelcome by rememberSaveable { mutableStateOf(!app.session.seenWelcome && !app.account.signedIn && !app.spotify.connected.value) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<Track?>(null) }

    LaunchedEffect(Unit) { app.player.connect() }

    // Sign-in callback from the website (Custom Tab → wave://auth?token=…)
    val pending by MainActivity.pendingToken.collectAsState()
    LaunchedEffect(pending) {
        val tok = pending ?: return@LaunchedEffect
        MainActivity.pendingToken.value = null
        app.account.signInWithToken(tok)
            .onSuccess { me ->
                showWelcome = false
                app.session.seenWelcome = true
                snackbar.showSnackbar("Signed in as ${me.display_name}")
            }
            .onFailure { snackbar.showSnackbar(it.message ?: "Sign-in didn't complete. Please try again.") }
    }

    // Spotify sign-in: the code exchange runs in the app's scope (see Spotify.finishLogin); here we only react.
    val spCallback by app.spotify.incoming.collectAsState()
    LaunchedEffect(spCallback) {
        val uri = spCallback ?: return@LaunchedEffect
        app.spotify.incoming.value = null
        app.spotify.finishLogin(uri)
    }
    val spDone by app.spotify.loginDone.collectAsState()
    LaunchedEffect(spDone) {
        if (spDone == 0) return@LaunchedEffect
        app.session.seenWelcome = true
        showWelcome = false
        navController.switchTab("home")
        snackbar.showSnackbar(if (app.api.isConfigured) "Spotify connected" else "Signed in with Spotify")
    }
    val spLoginError by app.spotify.loginError.collectAsState()
    LaunchedEffect(spLoginError) { spLoginError?.let { snackbar.showSnackbar(it) } }

    // Spotify player: poll only while Wave is on screen, surface its messages, and never play over Wave's own player.
    val spPlayer = app.spotifyPlayer
    val spState by spPlayer.state.collectAsState()
    val spConnected by app.spotify.connected.collectAsState()
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) spPlayer.setForeground(true)
            if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) spPlayer.setForeground(false)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(Unit) { spPlayer.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(spConnected) { if (!spConnected) spPlayer.clear() else spPlayer.setForeground(true) }
    LaunchedEffect(playerState.isPlaying) { if (playerState.isPlaying) spPlayer.pauseIfPlaying() }
    val showSpotifyBar = spState.active && spState.track != null && (spState.playing || !playerState.isPlaying || playerState.current == null)
    var spExpanded by remember { mutableStateOf(false) }

    // Media notification permission (Android 13+), asked the first time something plays.
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(playerState.current != null) {
        if (playerState.current != null && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(playerState.message) { playerState.message?.let { if (!expanded) snackbar.showSnackbar(it) } }

    val signIn: () -> Unit = {
        val site = BuildConfig.WAVE_SITE_URL
        if (!app.api.isConfigured || site.isBlank()) {
            // Wave accounts live on the website, which isn't live yet: until then your Spotify account is your login.
            when {
                app.spotify.connected.value -> { showWelcome = false; navController.switchTab("profile") }
                app.spotify.isConfigured -> openInTab(context, app.spotify.beginLogin().toString())
                else -> scope.launch { snackbar.showSnackbar("Sign-in isn't set up in this build yet.") }
            }
        } else openInTab(context, "$site/AppAuth")
    }
    val nav = remember(navController) {
        Nav(
            track = { navController.navigate("track/$it") },
            artist = { navController.navigate("artist/$it") },
            album = { navController.navigate("album/$it") },
            playlist = { navController.navigate("playlist/$it") },
            genre = { navController.navigate("genre/${Uri.encode(it)}") },
            route = { r -> if (TABS.any { it.route == r }) navController.switchTab(r) else navController.navigate(r) },
            back = { if (!navController.popBackStack()) navController.switchTab("home") },
            signIn = signIn,
            trackActions = { actionsFor = it },
        )
    }

    val chrome = route !in NO_CHROME
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomPadding = (if (playerState.current != null || showSpotifyBar) 170.dp else 100.dp) + navInset

    val appScale by animateFloatAsState(if (revealed) 1f else 1.08f, tween(700), label = "appScale")
    val appAlpha by animateFloatAsState(if (revealed) 1f else 0f, tween(500), label = "appAlpha")

    CompositionLocalProvider(LocalNav provides nav) {
        Box(Modifier.fillMaxSize().waveBackground()) {
            Box(Modifier.fillMaxSize().graphicsLayer { scaleX = appScale; scaleY = appScale; alpha = appAlpha }) {
                NavHost(navController, startDestination = "home", modifier = Modifier.fillMaxSize()) {
                    composable("home") { HomeScreen(bottomPadding) }
                    composable("search") { SearchScreen(bottomPadding) }
                    composable("library") { LibraryScreen(bottomPadding) }
                    composable("profile") { ProfileScreen(bottomPadding) }
                    composable("track/{id}") { TrackScreen(it.arguments?.getString("id").orEmpty(), bottomPadding) }
                    composable("artist/{id}") { ArtistScreen(it.arguments?.getString("id").orEmpty(), bottomPadding) }
                    composable("album/{id}") { AlbumScreen(it.arguments?.getString("id").orEmpty(), bottomPadding) }
                    composable("playlist/{id}") { PlaylistScreen(it.arguments?.getString("id").orEmpty(), bottomPadding) }
                    composable("genre/{name}") { GenreScreen(it.arguments?.getString("name").orEmpty(), bottomPadding) }
                    composable("studio") { StudioScreen(bottomPadding) }
                    composable("upload/{id}") { UploadScreen(it.arguments?.getString("id") ?: "new") }
                    composable("apply") { ApplyMusicianScreen() }
                    composable("editprofile") { EditProfileScreen() }
                    composable("admin") { AdminScreen(bottomPadding) }
                    composable("signin") { SignInWebScreen() }
                    composable("spotify") { SpotifyScreen(bottomPadding) }
                    composable("spotify/{tab}") { SpotifyScreen(bottomPadding, it.arguments?.getString("tab")) }
                    composable("audius") { AudiusScreen(bottomPadding) }
                    composable("audius/{genre}") { AudiusScreen(bottomPadding, it.arguments?.getString("genre")) }
                }

                if (chrome) {
                    // soft scrim so content fades out behind the floating glass bar
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottomPadding * 0.85f)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Wave.Black.copy(alpha = .78f)))))
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                            if (showSpotifyBar) SpotifyMiniPlayer(spState, onExpand = { spExpanded = true })
                            else MiniPlayer(playerState, onExpand = { expanded = true })
                        }
                        BottomBar(route, navController)
                    }
                }

            }

            AnimatedVisibility(
                visible = expanded && playerState.current != null,
                enter = slideInVertically(tween(380)) { it } + fadeIn(),
                exit = slideOutVertically(tween(320)) { it } + fadeOut(),
            ) {
                FullPlayer(playerState, onCollapse = { expanded = false })
            }

            AnimatedVisibility(
                visible = spExpanded && spState.track != null,
                enter = slideInVertically(tween(380)) { it } + fadeIn(),
                exit = slideOutVertically(tween(320)) { it } + fadeOut(),
            ) {
                SpotifyFullPlayer(spState, onCollapse = { spExpanded = false })
            }

            if (showWelcome) {
                Box(Modifier.fillMaxSize().graphicsLayer { scaleX = appScale; scaleY = appScale; alpha = appAlpha }) {
                    WelcomeScreen(
                        onSignIn = { app.session.seenWelcome = true; signIn() },
                        onBrowse = { app.session.seenWelcome = true; showWelcome = false },
                    )
                }
            }

            actionsFor?.let { t -> TrackActionsSheet(t) { actionsFor = null } }

            if (showIntro) {
                IntroAnimation(onReveal = { revealed = true }, onFinished = { showIntro = false; revealed = true })
            }

            // On top of everything (welcome screen included), so messages are never hidden.
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (showWelcome) navInset + 24.dp else bottomPadding))
        }
    }
}

private fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(route: String?, navController: NavHostController) {
    val shape = RoundedCornerShape(32.dp)
    // Keep the last tab highlighted while on a sub-screen (artist, Spotify…).
    var lastTab by rememberSaveable { mutableIntStateOf(0) }
    val sel = TABS.indexOfFirst { it.route == route }.takeIf { it >= 0 }?.also { lastTab = it } ?: lastTab
    val prevSel = remember { mutableIntStateOf(sel) }
    val dir = remember(sel) { val d = if (sel >= prevSel.intValue) 1 else -1; prevSel.intValue = sel; d }

    BoxWithConstraints(
        Modifier
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 10.dp)
            .fillMaxWidth()
            .height(68.dp)
            .frosted(shape)
            .padding(6.dp),
    ) {
        val tabW = maxWidth / TABS.size
        // Liquid pill: the leading edge springs ahead and the trailing edge follows,
        // so the glass stretches over onto the next tab, then settles into shape.
        val lead = spring<Dp>(dampingRatio = 0.7f, stiffness = 560f)
        val trail = spring<Dp>(dampingRatio = 0.82f, stiffness = 160f)
        val left by animateDpAsState(tabW * sel, if (dir > 0) trail else lead, label = "pillL")
        val right by animateDpAsState(tabW * (sel + 1), if (dir > 0) lead else trail, label = "pillR")
        val stretch = ((right - left) / tabW - 1f).coerceIn(0f, 2f)
        val pillShape = RoundedCornerShape(26.dp)
        Box(
            Modifier
                .offset(x = left)
                .width(right - left)
                .fillMaxHeight()
                .graphicsLayer { scaleY = 1f - 0.12f * stretch.coerceAtMost(1f) }
                .clip(pillShape)
                .background(Wave.Electric.copy(alpha = .11f))
                .border(1.dp, Wave.Electric.copy(alpha = .22f), pillShape),
        )
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            TABS.forEachIndexed { i, tab ->
                val selected = i == sel
                val tint by animateColorAsState(if (selected) Wave.Electric else Wave.Muted, tween(220), label = "tabTint")
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { navController.switchTab(tab.route) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(tab.icon, tab.label, tint = tint, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(tab.label, color = tint, style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}
