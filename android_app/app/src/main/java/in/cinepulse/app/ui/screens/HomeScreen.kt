package `in`.cinepulse.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import `in`.cinepulse.app.data.*
import `in`.cinepulse.app.ui.components.*
import `in`.cinepulse.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class PageCategory(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    TV("TV Shows"),
    WEB_SERIES("Web Series")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    feed: CinePulseFeed?,
    isLoading: Boolean,
    isRefreshing: Boolean,
    errorMessage: String?,
    watchlistKeys: Set<String>,
    onRefresh: () -> Unit,
    onMovieClick: (MovieItem) -> Unit,
    onWatchTrailer: (MovieItem) -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit,
    onFreeMovieClick: (FreeMovieItem) -> Unit,
    onSurprisePick: (MovieItem) -> Unit
) {
    var selectedCategory by remember { mutableStateOf(PageCategory.ALL) }
    var selectedOtt by remember { mutableStateOf("") }
    var selectedMood by remember { mutableStateOf("") }
    var selectedFreeLang by remember { mutableStateOf("All") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    LaunchedEffect(selectedCategory) {
        listState.scrollToItem(0)
    }

    if (isLoading && feed == null) {
        SciFiBackdrop {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                NeonBeamBox(
                    cornerRadius = 20.dp,
                    canalWidth = 2.4.dp,
                    palette = NeonPalettes.CyberCyan,
                    dualBeam = false
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(color = CineCyan, strokeWidth = 3.dp)
                        Text("SYNCING INDIA OTT MATRIX...", color = CineCyan, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
                    }
                }
            }
        }
        return
    }

    if (errorMessage != null && feed == null) {
        SciFiBackdrop {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                NeonBeamBox(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp,
                    canalWidth = 2.4.dp,
                    palette = NeonPalettes.CrimsonPulse,
                    dualBeam = false
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Filled.WifiOff, contentDescription = null, tint = CineCrimson, modifier = Modifier.size(48.dp))
                        Text("Signal Lost • Offline", color = CineText, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        Text(errorMessage, color = CineMuted, fontSize = 13.sp)
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(containerColor = CineCyan, contentColor = CineBg),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Reconnect", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
        return
    }

    val safeFeed = feed ?: return

    fun matchesItem(m: MovieItem, rowKey: String): Boolean {
        if (selectedCategory == PageCategory.MOVIES && m.mediaType == "tv") return false
        if ((selectedCategory == PageCategory.TV || selectedCategory == PageCategory.WEB_SERIES) && m.mediaType != "tv") return false

        if (selectedOtt.isNotEmpty()) {
            if (selectedOtt == "imdb8") {
                if ((m.imdbRating ?: 0.0) < 8.0) return false
            } else {
                val hub = safeFeed.ottHubs.find { it.slug == selectedOtt }
                if (hub != null) {
                    val inRow = hub.rowKeys.contains(rowKey)
                    val provL = m.watchProvider.lowercase()
                    val matchedProv = hub.match.any { provL.contains(it.lowercase()) }
                    if (!inRow && !matchedProv) return false
                }
            }
        }

        if (selectedMood.isNotEmpty()) {
            val mood = safeFeed.moodFilters.find { it.slug == selectedMood }
            if (mood != null) {
                if (!mood.genres.isNullOrEmpty()) {
                    val gl = m.genres.lowercase()
                    if (mood.genres.none { gl.contains(it.lowercase()) }) return false
                }
                if (!mood.languages.isNullOrEmpty()) {
                    if (m.language.uppercase() !in mood.languages) return false
                }
                if (mood.minRating != null && (m.imdbRating ?: 0.0) < mood.minRating) return false
                if (mood.maxRuntime != null) {
                    val rt = m.runtime ?: 0
                    if (m.mediaType == "tv" || rt <= 0 || rt > mood.maxRuntime) return false
                }
            }
        }
        return true
    }

    val visibleRows = remember(safeFeed, selectedCategory, selectedOtt, selectedMood) {
        val hasFilters = selectedOtt.isNotEmpty() || selectedMood.isNotEmpty()
        val mapped = safeFeed.rows.mapNotNull { row ->
            if (row.type == "free") {
                if (selectedCategory == PageCategory.TV || selectedCategory == PageCategory.WEB_SERIES) return@mapNotNull null
                if ((selectedOtt.isNotEmpty() && selectedOtt != "free") || selectedMood.isNotEmpty()) return@mapNotNull null
                row to emptyList<MovieItem>()
            } else {
                if (selectedCategory == PageCategory.WEB_SERIES && !row.series) return@mapNotNull null
                var list = (safeFeed.rowData[row.key] ?: emptyList()).filter { matchesItem(it, row.key) }
                if (row.type == "top10") list = list.take(10)
                val minReq = if (row.type == "top10" || hasFilters) 1 else 3
                if (list.size >= minReq) row to list else null
            }
        }
        // Make each category tab genuinely distinct & immediately noticeable at the top!
        when (selectedCategory) {
            PageCategory.WEB_SERIES -> {
                val priority = listOf(
                    "web_series", "mx_player_series", "ott_netflix", "ott_prime",
                    "ott_hotstar", "ott_zee5", "hindi", "south_indian",
                    "korean", "anime", "top10_india", "new_on_ott", "top_rated"
                )
                mapped.sortedBy { (row, _) ->
                    val idx = priority.indexOf(row.key)
                    if (idx >= 0) idx else 100
                }
            }
            PageCategory.TV -> {
                val priority = listOf(
                    "trending_india", "trending_world", "korean", "anime",
                    "top10_india", "ott_netflix", "ott_prime", "ott_hotstar",
                    "ott_zee5", "web_series", "mx_player_series", "top_rated"
                )
                mapped.sortedBy { (row, _) ->
                    val idx = priority.indexOf(row.key)
                    if (idx >= 0) idx else 100
                }
            }
            else -> mapped
        }
    }

    val filteredHero = remember(safeFeed, selectedCategory, visibleRows) {
        when (selectedCategory) {
            PageCategory.ALL -> safeFeed.heroItems.take(5)
            PageCategory.MOVIES -> {
                val direct = safeFeed.heroItems.filter { it.mediaType != "tv" }
                val backfill = visibleRows
                    .filter { it.first.type != "free" }
                    .flatMap { it.second }
                    .filter { it.mediaType != "tv" && it.backdropUrl.isNotBlank() }
                (direct + backfill).distinctBy { it.uniqueKey }.take(5)
            }
            PageCategory.TV -> {
                val direct = safeFeed.heroItems.filter { it.mediaType == "tv" }
                val tvPool = visibleRows
                    .filter { it.first.key != "web_series" && it.first.key != "mx_player_series" && it.first.type != "free" }
                    .flatMap { it.second }
                    .filter { it.mediaType == "tv" }
                val fallbackTv = visibleRows
                    .filter { it.first.type != "free" }
                    .flatMap { it.second }
                    .filter { it.mediaType == "tv" }
                val withBackdrop = (direct + tvPool + fallbackTv).distinctBy { it.uniqueKey }.filter { it.backdropUrl.isNotBlank() }
                (if (withBackdrop.isNotEmpty()) withBackdrop else (direct + tvPool + fallbackTv).distinctBy { it.uniqueKey }).take(5)
            }
            PageCategory.WEB_SERIES -> {
                val tvTrendingKeys = (safeFeed.rowData["trending_india"].orEmpty() + safeFeed.rowData["trending_world"].orEmpty())
                    .filter { it.mediaType == "tv" }
                    .map { it.uniqueKey }
                    .toSet()
                val ottSeriesPool = visibleRows
                    .filter { it.first.key in setOf("ott_netflix", "ott_prime", "ott_hotstar", "mx_player_series", "ott_zee5") }
                    .flatMap { it.second }
                    .filter { it.mediaType == "tv" && it.uniqueKey !in tvTrendingKeys }
                val wsPool = visibleRows
                    .filter { it.first.key in setOf("web_series", "mx_player_series", "ott_netflix", "ott_prime", "ott_hotstar", "ott_zee5") }
                    .flatMap { it.second }
                    .filter { it.mediaType == "tv" }
                val withBackdrop = (ottSeriesPool + wsPool).distinctBy { it.uniqueKey }.filter { it.backdropUrl.isNotBlank() }
                (if (withBackdrop.isNotEmpty()) withBackdrop else (ottSeriesPool + wsPool).distinctBy { it.uniqueKey }).take(5)
            }
        }
    }

    val totalFilteredCount = remember(visibleRows) {
        visibleRows.filter { it.first.type != "free" }.flatMap { it.second }.distinctBy { it.uniqueKey }.size
    }

    SciFiBackdrop {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 104.dp)
            ) {
                // Sci-Fi Branded Header + Category Filter
                item(key = "header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(CineCyan)
                                )
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)) { append("CINE") }
                                        withStyle(SpanStyle(color = CineCyan, fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)) { append("PULSE") }
                                    },
                                    fontSize = 23.sp
                                )
                            }
                            NeonBeamBox(
                                cornerRadius = 99.dp,
                                canalWidth = 1.5.dp,
                                palette = NeonPalettes.CyberCyan,
                                innerBackground = Color(0xFF0A1224)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = CineCyan, modifier = Modifier.size(13.dp))
                                    Text("INDIA OTT • LIVE", color = CineText, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PageCategory.entries) { cat ->
                                val active = selectedCategory == cat
                                Surface(
                                    onClick = { selectedCategory = cat },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (active) CineCyan.copy(alpha = 0.22f) else CineSurface,
                                    border = BorderStroke(
                                        width = if (active) 1.3.dp else 1.dp,
                                        color = if (active) CineCyan else Color(0x2838BDF8)
                                    )
                                ) {
                                    Text(
                                        text = cat.label,
                                        color = if (active) Color.White else CineMuted,
                                        fontSize = 12.sp,
                                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 5-Slide Auto-Scrolling Hero Spotlight Carousel with SINGLE Neon Laser Beam!
                if (filteredHero.isNotEmpty()) {
                    item(key = "hero") {
                        HeroCarousel(
                            items = filteredHero,
                            category = selectedCategory,
                            watchlistKeys = watchlistKeys,
                            onMovieClick = onMovieClick,
                            onWatchTrailer = onWatchTrailer,
                            onToggleWatchlist = onToggleWatchlist
                        )
                    }
                }

                // Quick OTT Platform Filter Pills
                item(key = "ott_pills") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            OttPill(label = "All OTT", selected = selectedOtt.isEmpty()) { selectedOtt = "" }
                        }
                        items(safeFeed.ottHubs, key = { it.slug }) { hub ->
                            OttPill(label = hub.label, selected = selectedOtt == hub.slug) {
                                selectedOtt = if (selectedOtt == hub.slug) "" else hub.slug
                            }
                        }
                        item {
                            OttPill(label = "★ IMDb 8+", selected = selectedOtt == "imdb8", gold = true) {
                                selectedOtt = if (selectedOtt == "imdb8") "" else "imdb8"
                            }
                        }
                    }
                }

                // 1-Tap Mood Picker Row
                if (safeFeed.moodFilters.isNotEmpty()) {
                    item(key = "mood_pills") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item {
                                Text("MOOD:", color = CineCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                            }
                            items(safeFeed.moodFilters, key = { it.slug }) { mood ->
                                val active = selectedMood == mood.slug
                                Surface(
                                    onClick = { selectedMood = if (active) "" else mood.slug },
                                    shape = RoundedCornerShape(99.dp),
                                    color = if (active) CineViolet.copy(alpha = 0.28f) else Color(0xAA0D1322),
                                    border = BorderStroke(1.dp, if (active) CineMagenta else Color(0x338B5CF6))
                                ) {
                                    Text(
                                        text = mood.label,
                                        color = if (active) Color.White else CineTextSoft,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Active category/filter status strip
                if (selectedCategory != PageCategory.ALL || selectedOtt.isNotEmpty() || selectedMood.isNotEmpty()) {
                    item(key = "active_filter_bar") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${selectedCategory.label} • ${visibleRows.size} sections • $totalFilteredCount titles",
                                color = CineCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            TextButton(onClick = { selectedCategory = PageCategory.ALL; selectedOtt = ""; selectedMood = "" }) {
                                Text("Reset", color = CineCrimson, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Category Carousels — Single Rotating Neon Beam on HEADINGS Only (Clean Calm Cards!)
                itemsIndexed(visibleRows, key = { _, pair -> "${selectedCategory.name}-${pair.first.key}" }) { rowIndex, (row, movies) ->
                    if (row.type == "free") {
                        FreeMoviesRow(
                            title = row.title,
                            movies = safeFeed.freeMovies,
                            languages = listOf("All") + safeFeed.freeMoviesLanguages,
                            selectedLang = selectedFreeLang,
                            onSelectLang = { selectedFreeLang = it },
                            onFreeClick = onFreeMovieClick
                        )
                    } else if (row.type == "top10") {
                        Top10Row(
                            title = row.title,
                            categoryKey = selectedCategory.name,
                            movies = movies,
                            watchlistKeys = watchlistKeys,
                            onMovieClick = onMovieClick,
                            onToggleWatchlist = onToggleWatchlist
                        )
                    } else {
                        val palette = when {
                            row.series -> NeonPalettes.VioletSeries
                            rowIndex % 3 == 0 -> NeonPalettes.CyberCyan
                            rowIndex % 3 == 1 -> NeonPalettes.VioletSeries
                            else -> NeonPalettes.CrimsonPulse
                        }
                        val accent = when {
                            row.series -> CineMagenta
                            rowIndex % 3 == 0 -> CineCyan
                            rowIndex % 3 == 1 -> CineViolet
                            else -> CineCrimson
                        }
                        val platformOverride = when (row.key) {
                            "ott_netflix" -> "Netflix"
                            "ott_prime" -> "Amazon Prime Video"
                            "ott_hotstar" -> "JioHotstar"
                            "ott_zee5" -> "Zee5"
                            "mx_player_movies", "mx_player_series" -> "Amazon MX Player"
                            else -> ""
                        }
                        StandardMovieRow(
                            title = row.title,
                            categoryKey = selectedCategory.name,
                            movies = movies,
                            palette = palette,
                            accentColor = accent,
                            phaseOffset = (rowIndex * 67f) % 360f,
                            platformOverride = platformOverride,
                            watchlistKeys = watchlistKeys,
                            onMovieClick = onMovieClick,
                            onToggleWatchlist = onToggleWatchlist
                        )
                    }
                }

                if (visibleRows.isEmpty()) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("No matching titles found", color = CineText, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Button(
                                onClick = { selectedOtt = ""; selectedMood = ""; selectedCategory = PageCategory.ALL },
                                colors = ButtonDefaults.buttonColors(containerColor = CineCyan, contentColor = CineBg)
                            ) {
                                Text("Reset Filters", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Sci-Fi Glowing Neon-Bordered Surprise Me Pill Button (Single Rotating Light)
        NeonBeamBox(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp),
            cornerRadius = 99.dp,
            canalWidth = 2.2.dp,
            palette = NeonPalettes.CyberCyan,
            dualBeam = false,
            innerBackground = Color(0xFF0E162B)
        ) {
            Row(
                modifier = Modifier
                    .clickable {
                        val pool = visibleRows
                            .filter { it.first.type != "free" }
                            .flatMap { it.second }
                            .distinctBy { it.uniqueKey }
                        val highRated = pool.filter { (it.imdbRating ?: 0.0) >= 7.0 }
                        val pick = (if (highRated.size >= 3) highRated else pool).randomOrNull()
                        if (pick != null) onSurprisePick(pick)
                    }
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF1E1B4B), Color(0xFF164E63), Color(0xFF4C0519))
                        )
                    )
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Casino, contentDescription = "Surprise Me", tint = CineCyan, modifier = Modifier.size(20.dp))
                Text("Surprise Me", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, letterSpacing = 0.4.sp)
            }
        }
    }
}

@Composable
private fun OttPill(label: String, selected: Boolean, gold: Boolean = false, onClick: () -> Unit) {
    val bg = when {
        selected && gold -> CineGold.copy(alpha = 0.25f)
        selected -> CineCyan.copy(alpha = 0.22f)
        else -> CineSurface
    }
    val fg = when {
        selected && gold -> CineGold
        selected -> Color.White
        else -> CineTextSoft
    }
    val borderCol = when {
        selected && gold -> CineGold
        selected -> CineCyan
        gold -> CineGold.copy(alpha = 0.35f)
        else -> Color(0x2838BDF8)
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(99.dp),
        color = bg,
        border = BorderStroke(if (selected) 1.3.dp else 1.dp, borderCol)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun HeroCarousel(
    items: List<MovieItem>,
    category: PageCategory,
    watchlistKeys: Set<String>,
    onMovieClick: (MovieItem) -> Unit,
    onWatchTrailer: (MovieItem) -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { items.size })
    val scope = rememberCoroutineScope()
    val heroAccent = when (category) {
        PageCategory.TV, PageCategory.WEB_SERIES -> CineViolet
        PageCategory.MOVIES -> CineGold
        PageCategory.ALL -> CineCyan
    }

    LaunchedEffect(category, items.firstOrNull()?.uniqueKey) {
        pagerState.scrollToPage(0)
    }

    LaunchedEffect(category, items.size, pagerState.currentPage) {
        if (items.size > 1) {
            delay(6500)
            val next = (pagerState.currentPage + 1) % items.size
            pagerState.animateScrollToPage(next)
        }
    }

    NeonBeamBox(
        modifier = Modifier
            .fillMaxWidth()
            .height(352.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        cornerRadius = 18.dp,
        canalWidth = 2.6.dp,
        palette = when (category) {
            PageCategory.TV, PageCategory.WEB_SERIES -> NeonPalettes.VioletSeries
            PageCategory.MOVIES -> NeonPalettes.GoldTop10
            PageCategory.ALL -> NeonPalettes.HeroDual
        },
        dualBeam = false,
        innerBackground = CineSurface
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                val movie = items[page]
                val saved = watchlistKeys.contains(movie.uniqueKey)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onMovieClick(movie) }
                ) {
                    AsyncImage(
                        model = movie.backdropUrl.ifBlank { movie.posterUrl },
                        contentDescription = movie.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x40060913),
                                        Color(0xB2060913),
                                        Color(0xFA060913)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Surface(
                            color = Color(0xCC0A1628),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, CineCyan)
                        ) {
                            val yr = if (movie.releaseYear.isNotBlank()) " • ${movie.releaseYear}" else ""
                            val tag = when (category) {
                                PageCategory.ALL -> if (movie.mediaType == "tv") "SERIES" else "TRENDING"
                                PageCategory.MOVIES -> "MOVIE"
                                PageCategory.TV -> "TV SHOW"
                                PageCategory.WEB_SERIES -> "WEB SERIES"
                            }
                            Text(
                                text = "⚡ #${page + 1} $tag$yr",
                                color = CineCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = movie.title,
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 28.sp
                        )
                        Spacer(Modifier.height(5.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (movie.imdbRating != null) {
                                Text("★ ${String.format("%.1f", movie.imdbRating)}", color = CineGold, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                            }
                            if (movie.genreList.isNotEmpty()) {
                                Text(
                                    movie.genreList.take(2).joinToString(" • "),
                                    color = CineTextSoft,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (movie.primaryProvider.isNotBlank()) {
                                Surface(
                                    color = CineViolet.copy(alpha = 0.28f),
                                    shape = RoundedCornerShape(99.dp),
                                    border = BorderStroke(0.8.dp, CineViolet.copy(alpha = 0.7f))
                                ) {
                                    Text(
                                        text = movie.primaryProvider,
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF0284C7), Color(0xFF06B6D4), Color(0xFF8B5CF6))
                                        )
                                    )
                                    .border(1.dp, Color(0x88FFFFFF), RoundedCornerShape(10.dp))
                                    .clickable { if (movie.trailerYoutubeKey.isNotBlank()) onWatchTrailer(movie) else onMovieClick(movie) }
                                    .padding(horizontal = 15.dp, vertical = 9.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        if (movie.trailerYoutubeKey.isNotBlank()) "Trailer" else "Explore",
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onMovieClick(movie) },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = Color(0x880D1322),
                                    contentColor = Color.White
                                ),
                                border = BorderStroke(1.dp, CineCyan.copy(alpha = 0.6f)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Details", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            IconButton(
                                onClick = { onToggleWatchlist(movie) },
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (saved) CineGold else Color(0x880D1322))
                                    .border(1.dp, if (saved) CineGold else CineCyan.copy(alpha = 0.5f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                    contentDescription = "Save to My List",
                                    tint = if (saved) CineBg else CineCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Hero Prev / Next Arrow Buttons (easy mouse/BlueStacks & tap navigation)
            if (items.size > 1) {
                HeroNavArrow(
                    icon = Icons.Filled.ChevronLeft,
                    contentDescription = "Previous spotlight",
                    accentColor = heroAccent,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(y = (-36).dp)
                        .padding(start = 10.dp),
                    onClick = {
                        val prev = if (pagerState.currentPage > 0) pagerState.currentPage - 1 else items.lastIndex
                        scope.launch { pagerState.animateScrollToPage(prev) }
                    }
                )
                HeroNavArrow(
                    icon = Icons.Filled.ChevronRight,
                    contentDescription = "Next spotlight",
                    accentColor = heroAccent,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .offset(y = (-36).dp)
                        .padding(end = 10.dp),
                    onClick = {
                        val next = (pagerState.currentPage + 1) % items.size
                        scope.launch { pagerState.animateScrollToPage(next) }
                    }
                )
            }

            // 5-Slide Clickable Glowing Neon Progress Indicators
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(items.size) { idx ->
                    val active = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                scope.launch { pagerState.animateScrollToPage(idx) }
                            }
                            .padding(horizontal = 3.dp, vertical = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(if (active) 24.dp else 10.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) heroAccent else Color(0x66FFFFFF))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroNavArrow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color(0xC2071022))
            .border(1.2.dp, accentColor.copy(alpha = 0.72f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(24.dp)
        )
    }
}

private fun Modifier.horizontalMouseWheelScroll(
    state: LazyListState,
    scope: kotlinx.coroutines.CoroutineScope
): Modifier = this.pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Scroll) {
                val change = event.changes.firstOrNull() ?: continue
                val dx = change.scrollDelta.x
                val dy = change.scrollDelta.y
                val delta = when {
                    abs(dx) > 0.01f -> dx * 96f
                    event.keyboardModifiers.isShiftPressed && abs(dy) > 0.01f -> dy * 96f
                    else -> 0f
                }
                if (delta != 0f) {
                    change.consume()
                    scope.launch { state.animateScrollBy(delta) }
                }
            }
        }
    }
}

@Composable
private fun Top10Row(
    title: String,
    categoryKey: String,
    movies: List<MovieItem>,
    watchlistKeys: Set<String>,
    onMovieClick: (MovieItem) -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit
) {
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val canPrev by remember { derivedStateOf { rowState.canScrollBackward } }
    val canNext by remember { derivedStateOf { rowState.canScrollForward } }
    val scrollStep = {
        val vp = rowState.layoutInfo.viewportSize.width
        if (vp > 0) vp * 0.78f else 640f
    }

    Column(modifier = Modifier.padding(top = 14.dp)) {
        SciFiSectionHeader(
            title = title,
            accentColor = CineGold,
            palette = NeonPalettes.GoldTop10,
            phaseOffset = 0f,
            subtitle = "TOP ${movies.size}",
            canScrollPrev = canPrev,
            canScrollNext = canNext,
            onPrev = { scope.launch { rowState.animateScrollBy(-scrollStep()) } },
            onNext = { scope.launch { rowState.animateScrollBy(scrollStep()) } }
        )
        Spacer(Modifier.height(4.dp))
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth().horizontalMouseWheelScroll(rowState, scope),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(movies, key = { i, m -> "$categoryKey-t10-${i}-${m.uniqueKey}" }) { index, movie ->
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "${index + 1}",
                        style = TextStyle(
                            brush = Brush.verticalGradient(
                                listOf(CineCyan, CineViolet, Color(0xFF1E293B))
                            ),
                            fontSize = 68.sp,
                            fontWeight = FontWeight.Black
                        ),
                        modifier = Modifier.padding(end = 3.dp, bottom = 18.dp)
                    )
                    MoviePosterCard(
                        movie = movie,
                        isSaved = watchlistKeys.contains(movie.uniqueKey),
                        onClick = { onMovieClick(movie) },
                        onToggleWatchlist = { onToggleWatchlist(movie) },
                        borderColor = CineGold.copy(alpha = 0.38f)
                    )
                }
            }
        }
    }
}

@Composable
private fun StandardMovieRow(
    title: String,
    categoryKey: String,
    movies: List<MovieItem>,
    palette: NeonBeamPalette,
    accentColor: Color,
    phaseOffset: Float,
    platformOverride: String = "",
    watchlistKeys: Set<String>,
    onMovieClick: (MovieItem) -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit
) {
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val canPrev by remember { derivedStateOf { rowState.canScrollBackward } }
    val canNext by remember { derivedStateOf { rowState.canScrollForward } }
    val scrollStep = {
        val vp = rowState.layoutInfo.viewportSize.width
        if (vp > 0) vp * 0.78f else 640f
    }

    Column(modifier = Modifier.padding(top = 14.dp)) {
        SciFiSectionHeader(
            title = title,
            accentColor = accentColor,
            palette = palette,
            phaseOffset = phaseOffset,
            subtitle = "${movies.size}",
            canScrollPrev = canPrev,
            canScrollNext = canNext,
            onPrev = { scope.launch { rowState.animateScrollBy(-scrollStep()) } },
            onNext = { scope.launch { rowState.animateScrollBy(scrollStep()) } }
        )
        Spacer(Modifier.height(4.dp))
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth().horizontalMouseWheelScroll(rowState, scope),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            itemsIndexed(movies, key = { _, it -> "$categoryKey-$title-${it.uniqueKey}" }) { _, movie ->
                MoviePosterCard(
                    movie = movie,
                    isSaved = watchlistKeys.contains(movie.uniqueKey),
                    onClick = { onMovieClick(movie) },
                    onToggleWatchlist = { onToggleWatchlist(movie) },
                    borderColor = accentColor.copy(alpha = 0.30f),
                    platformOverride = platformOverride
                )
            }
        }
    }
}

@Composable
fun MoviePosterCard(
    movie: MovieItem,
    isSaved: Boolean,
    onClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color = Color(0x3838BDF8),
    platformOverride: String = ""
) {
    val countdown = remember(movie.releaseDate) { movie.comingSoonCountdown() }
    Column(
        modifier = modifier
            .width(128.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(CineSurface)
                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
        ) {
            AsyncImage(
                model = movie.posterUrl,
                contentDescription = movie.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Top-left Rating or Coming Soon Countdown
            if (countdown.isNotEmpty()) {
                Surface(
                    color = Color(0xE0071224),
                    shape = RoundedCornerShape(5.dp),
                    border = BorderStroke(0.8.dp, CineCyan.copy(alpha = 0.7f)),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                ) {
                    Text(countdown, color = CineCyan, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }
            } else if (movie.imdbRating != null) {
                Surface(
                    color = Color(0xD6060913),
                    shape = RoundedCornerShape(5.dp),
                    border = BorderStroke(0.7.dp, CineGold.copy(alpha = 0.55f)),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                ) {
                    Text(
                        text = "★ ${String.format("%.1f", movie.imdbRating)}",
                        color = CineGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // Top-right Watchlist bookmark toggle
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (isSaved) CineGold else Color(0xCC060913))
                    .border(0.8.dp, if (isSaved) CineGold else CineCyan.copy(alpha = 0.5f), CircleShape)
                    .clickable(onClick = onToggleWatchlist),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = "Save",
                    tint = if (isSaved) CineBg else CineCyan,
                    modifier = Modifier.size(15.dp)
                )
            }

            // Bottom OTT Provider chip
            val badgeProvider = platformOverride.ifBlank { movie.primaryProvider }
            if (badgeProvider.isNotBlank()) {
                Surface(
                    color = Color(0xDD060913),
                    shape = RoundedCornerShape(99.dp),
                    border = BorderStroke(0.7.dp, CineCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                ) {
                    Text(
                        text = badgeProvider,
                        color = CineText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = movie.title,
            color = CineText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FreeMoviesRow(
    title: String,
    movies: List<FreeMovieItem>,
    languages: List<String>,
    selectedLang: String,
    onSelectLang: (String) -> Unit,
    onFreeClick: (FreeMovieItem) -> Unit
) {
    val shown = remember(movies, selectedLang) {
        if (selectedLang == "All") movies else movies.filter { it.language.equals(selectedLang, ignoreCase = true) }
    }
    if (movies.isEmpty()) return
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val canPrev by remember { derivedStateOf { rowState.canScrollBackward } }
    val canNext by remember { derivedStateOf { rowState.canScrollForward } }
    val scrollStep = {
        val vp = rowState.layoutInfo.viewportSize.width
        if (vp > 0) vp * 0.78f else 640f
    }

    Column(modifier = Modifier.padding(top = 16.dp)) {
        SciFiSectionHeader(
            title = title,
            accentColor = CineGreen,
            palette = NeonPalettes.EmeraldFree,
            phaseOffset = 180f,
            subtitle = "FREE",
            canScrollPrev = canPrev,
            canScrollNext = canNext,
            onPrev = { scope.launch { rowState.animateScrollBy(-scrollStep()) } },
            onNext = { scope.launch { rowState.animateScrollBy(scrollStep()) } }
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(languages) { lang ->
                val active = selectedLang == lang
                Surface(
                    onClick = { onSelectLang(lang) },
                    shape = RoundedCornerShape(99.dp),
                    color = if (active) CineGreen.copy(alpha = 0.25f) else CineSurface,
                    border = BorderStroke(1.dp, if (active) CineMint else Color(0x2810B981))
                ) {
                    Text(
                        text = lang,
                        color = if (active) Color.White else CineMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth().horizontalMouseWheelScroll(rowState, scope),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(shown, key = { _, it -> it.youtubeVideoId }) { idx, fm ->
                Column(
                    modifier = Modifier
                        .width(224.dp)
                        .clickable { onFreeClick(fm) }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CineSurface)
                            .border(1.dp, CineGreen.copy(alpha = 0.34f), RoundedCornerShape(12.dp))
                    ) {
                        AsyncImage(
                            model = fm.thumbnailUrl,
                            contentDescription = fm.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            color = Color(0xE006281E),
                            shape = RoundedCornerShape(5.dp),
                            border = BorderStroke(1.dp, CineMint),
                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                        ) {
                            Text("FREE", color = CineMint, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(CineGreen, CineCyan))
                                )
                                .border(1.2.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Watch", tint = CineBg)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(fm.title, color = CineText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${fm.language} • ${fm.channelName}", color = CineMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
