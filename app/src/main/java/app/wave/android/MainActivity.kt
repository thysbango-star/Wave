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
import androidx.compose.runtime.LaunchedEffect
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
        enableEdgeToEdge()
        handleIntent(intent)
        setContent { WaveTheme { WaveRoot() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data: Uri = intent?.data ?: return
        if (WaveApp.instance.spotify.isCallback(data)) { pendingSpotify.value = data; return }
        if (data.scheme == "wave" && data.host == "auth") {
            val token = data.getQueryParameter("token") ?: data.getQueryParameter("access_token")
            if (!token.isNullOrBlank()) pendingToken.value = token
        }
    }

    companion object {
        /** Token handed back by the website's AppAuth page via wave://auth?token=… */
        val pendingToken = MutableStateFlow<String?>(null)
        /** Spotify PKCE redirect (wave-spotify-login://callback?code=…&state=…) */
        val pendingSpotify = MutableStateFlow<Uri?>(null)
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
    var showWelcome by rememberSaveable { mutableStateOf(!app.session.seenWelcome && !app.account.signedIn) }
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

    // Spotify PKCE callback → exchange the code for tokens
    val spCallback by MainActivity.pendingSpotify.collectAsState()
    LaunchedEffect(spCallback) {
        val uri = spCallback ?: return@LaunchedEffect
        MainActivity.pendingSpotify.value = null
        app.spotify.handleCallback(uri)
            .onSuccess { if (route != "spotify") navController.navigate("spotify"); snackbar.showSnackbar("Spotify connected") }
            .onFailure { snackbar.showSnackbar(it.message ?: "Spotify connection failed.") }
    }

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
        if (site.isBlank()) scope.launch { snackbar.showSnackbar("Sign-in isn't configured in this build (WAVE_SITE_URL missing).") }
        else openInTab(context, "$site/AppAuth")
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
    val bottomPadding = (if (playerState.current != null) 152.dp else 84.dp) + navInset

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
                    composable("audius") { AudiusScreen(bottomPadding) }
                }

                if (chrome) {
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                            MiniPlayer(playerState, onExpand = { expanded = true })
                        }
                        BottomBar(route, navController)
                    }
                }

                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPadding))
            }

            AnimatedVisibility(
                visible = expanded && playerState.current != null,
                enter = slideInVertically(tween(380)) { it } + fadeIn(),
                exit = slideOutVertically(tween(320)) { it } + fadeOut(),
            ) {
                FullPlayer(playerState, onCollapse = { expanded = false })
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
    Row(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Wave.Forest950.copy(alpha = 0.96f), Wave.Black)))
            .navigationBarsPadding()
            .padding(top = 10.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        TABS.forEach { tab ->
            val selected = route == tab.route
            Column(
                Modifier
                    .clip(CircleShape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { navController.switchTab(tab.route) }
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(tab.icon, tab.label, tint = if (selected) Wave.White else Wave.Faint, modifier = Modifier.size(26.dp))
                Text(tab.label, color = if (selected) Wave.White else Wave.Faint, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(3.dp))
                Box(Modifier.size(width = 14.dp, height = 3.dp).clip(CircleShape).background(if (selected) Wave.Electric else Color.Transparent))
            }
        }
    }
}
