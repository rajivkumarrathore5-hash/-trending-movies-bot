package `in`.cinepulse.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import `in`.cinepulse.app.data.*
import `in`.cinepulse.app.ui.components.NeonGlowDivider
import `in`.cinepulse.app.ui.components.ProvideNeonBeamClock
import `in`.cinepulse.app.ui.screens.*
import `in`.cinepulse.app.ui.theme.*
import kotlinx.coroutines.launch

private enum class BottomTab(val label: String) {
    HOME("Home"),
    SEARCH("Search"),
    WATCHLIST("My List"),
    MORE("More")
}

class MainActivity : ComponentActivity() {

    private lateinit var watchlistStore: WatchlistStore

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        watchlistStore = WatchlistStore(applicationContext)

        val deepLinkUri = intent?.data

        setContent {
            CinePulseTheme {
                ProvideNeonBeamClock {
                    CinePulseApp(
                        watchlistStore = watchlistStore,
                        initialDeepLink = deepLinkUri,
                        onOpenExternalUrl = { url -> openExternalUrl(url) },
                        onOpenOttPlatform = { provider, title, url -> openOttPlatform(provider, title, url) },
                        onCopyTitle = { title -> copyTitleWithToast(title) },
                        onShareText = { text -> shareText(text) }
                    )
                }
            }
        }
    }

    private fun copyTitleWithToast(title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        try {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("CinePulse Title", clean))
            Toast.makeText(this, "Copied \"$clean\"", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    private fun openOttPlatform(provider: String, title: String, url: String) {
        val cleanTitle = title.trim()
        if (cleanTitle.isNotEmpty()) {
            try {
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("CinePulse Title", cleanTitle))
                val label = if (provider == "In Theatres") "BookMyShow" else provider
                Toast.makeText(
                    this,
                    "Copied \"$cleanTitle\" — paste in $label search if needed",
                    Toast.LENGTH_LONG
                ).show()
            } catch (_: Exception) {
            }
        }
        openExternalUrl(url)
    }

    private fun openExternalUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Could not open link on this device", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, "Share via"))
    }
}

@Composable
private fun CinePulseApp(
    watchlistStore: WatchlistStore,
    initialDeepLink: Uri?,
    onOpenExternalUrl: (String) -> Unit,
    onOpenOttPlatform: (String, String, String) -> Unit,
    onCopyTitle: (String) -> Unit,
    onShareText: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var activeTab by remember { mutableStateOf(BottomTab.HOME) }
    var selectedMovie by remember { mutableStateOf<MovieItem?>(null) }

    var feed by remember { mutableStateOf<CinePulseFeed?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var watchlist by remember { mutableStateOf(watchlistStore.load()) }
    val watchlistKeys = remember(watchlist) { watchlist.map { it.uniqueKey }.toSet() }

    fun loadFeed(refresh: Boolean) {
        scope.launch {
            if (refresh) isRefreshing = true else isLoading = true
            errorMsg = null
            try {
                feed = CinePulseApi.fetchFeed()
            } catch (e: Exception) {
                errorMsg = e.message ?: "Network error"
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    // Initial load + handle incoming CinePulse deep links (/movie/<id>, /tv/<id>, /?list=...)
    LaunchedEffect(Unit) {
        loadFeed(refresh = false)
        initialDeepLink?.let { uri ->
            val segs = uri.pathSegments
            if (segs.size >= 2 && (segs[0] == "movie" || segs[0] == "tv")) {
                val id = segs[1].substringBefore("-").toIntOrNull()
                if (id != null) {
                    val detail = CinePulseApi.fetchRichDetail(segs[0], id)
                    if (detail != null) selectedMovie = detail
                }
            } else {
                val listParam = uri.getQueryParameter("list")
                if (!listParam.isNullOrBlank()) {
                    val shared = CinePulseApi.lookupWatchlist(listParam)
                    if (shared.isNotEmpty()) {
                        val (updated, added) = watchlistStore.mergeAll(shared)
                        watchlist = updated
                        activeTab = BottomTab.WATCHLIST
                        snackbarHostState.showSnackbar("Imported $added shared titles to My List!")
                    }
                }
            }
        }
    }

    BackHandler(enabled = selectedMovie != null || activeTab != BottomTab.HOME) {
        if (selectedMovie != null) {
            selectedMovie = null
        } else if (activeTab != BottomTab.HOME) {
            activeTab = BottomTab.HOME
        }
    }

    fun toggleWatchlist(item: MovieItem) {
        val (updated, added) = watchlistStore.toggle(item)
        watchlist = updated
        scope.launch {
            snackbarHostState.showSnackbar(
                if (added) "Saved \"${item.title}\" to My List" else "Removed \"${item.title}\" from My List"
            )
        }
    }

    fun shareMovie(movie: MovieItem) {
        val ratingPart = movie.imdbRating?.let { " (IMDb ${String.format("%.1f", it)}/10)" } ?: ""
        val provPart = if (movie.primaryProvider.isNotBlank()) " on ${movie.primaryProvider}" else ""
        onShareText("Check out ${movie.title}$ratingPart$provPart via CinePulse: ${movie.detailWebUrl}")
    }

    Scaffold(
        containerColor = CineBg,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = CineSurface2,
                    contentColor = CineText,
                    actionColor = CineCyan
                )
            }
        },
        bottomBar = {
            if (selectedMovie == null) {
                Column {
                    NeonGlowDivider()
                    NavigationBar(containerColor = Color(0xFF080D1B), contentColor = CineText) {
                        BottomTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    when (tab) {
                                        BottomTab.HOME -> Icon(Icons.Filled.Home, contentDescription = tab.label)
                                        BottomTab.SEARCH -> Icon(Icons.Filled.Search, contentDescription = tab.label)
                                        BottomTab.WATCHLIST -> {
                                            if (watchlist.isNotEmpty()) {
                                                BadgedBox(badge = { Badge(containerColor = CineCrimson) { Text("${watchlist.size}") } }) {
                                                    Icon(Icons.Filled.Bookmark, contentDescription = tab.label)
                                                }
                                            } else {
                                                Icon(Icons.Filled.Bookmark, contentDescription = tab.label)
                                            }
                                        }
                                        BottomTab.MORE -> Icon(Icons.Filled.Menu, contentDescription = tab.label)
                                    }
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CineCyan,
                                    selectedTextColor = CineCyan,
                                    unselectedIconColor = CineMuted,
                                    unselectedTextColor = CineMuted,
                                    indicatorColor = CineCyan.copy(alpha = 0.16f)
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(modifier = Modifier.padding(bottom = paddingValues.calculateBottomPadding())) {
            val detail = selectedMovie
            if (detail != null) {
                DetailScreen(
                    initialMovie = detail,
                    isSaved = watchlistKeys.contains(detail.uniqueKey),
                    ottSearchUrls = feed?.ottSearchUrls ?: emptyMap(),
                    onBack = { selectedMovie = null },
                    onToggleWatchlist = { toggleWatchlist(it) },
                    onOpenUrl = onOpenExternalUrl,
                    onOpenOttPlatform = onOpenOttPlatform,
                    onCopyTitle = onCopyTitle,
                    onShareMovie = { shareMovie(it) }
                )
            } else {
                when (activeTab) {
                    BottomTab.HOME -> HomeScreen(
                        feed = feed,
                        isLoading = isLoading,
                        isRefreshing = isRefreshing,
                        errorMessage = errorMsg,
                        watchlistKeys = watchlistKeys,
                        onRefresh = { loadFeed(refresh = true) },
                        onMovieClick = { selectedMovie = it },
                        onWatchTrailer = { m ->
                            if (m.trailerYoutubeKey.isNotBlank()) {
                                onOpenExternalUrl("https://www.youtube.com/watch?v=${m.trailerYoutubeKey}")
                            } else {
                                selectedMovie = m
                            }
                        },
                        onToggleWatchlist = { toggleWatchlist(it) },
                        onFreeMovieClick = { fm -> onOpenExternalUrl(fm.youtubeUrl) },
                        onSurprisePick = { pick ->
                            selectedMovie = pick
                            scope.launch { snackbarHostState.showSnackbar("Tonight's Pick: ${pick.title}") }
                        }
                    )

                    BottomTab.SEARCH -> SearchScreen(
                        watchlistKeys = watchlistKeys,
                        onMovieClick = { selectedMovie = it },
                        onToggleWatchlist = { toggleWatchlist(it) }
                    )

                    BottomTab.WATCHLIST -> WatchlistScreen(
                        watchlist = watchlist,
                        onMovieClick = { selectedMovie = it },
                        onToggleWatchlist = { toggleWatchlist(it) },
                        onShareWatchlist = {
                            val url = watchlistStore.buildShareableUrl(watchlist)
                            onShareText("Check out my weekend watchlist on CinePulse (${watchlist.size} picks): $url")
                        },
                        onClearWatchlist = {
                            watchlist = watchlistStore.clear()
                            scope.launch { snackbarHostState.showSnackbar("Watchlist cleared") }
                        }
                    )

                    BottomTab.MORE -> MoreScreen(
                        lastUpdated = feed?.lastUpdated,
                        onOpenUrl = onOpenExternalUrl,
                        onShareApp = {
                            onShareText("Discover Top 10 OTT movies, web series & free movies in India on CinePulse: ${CinePulseApi.BASE_URL}")
                        }
                    )
                }
            }
        }
    }
}
