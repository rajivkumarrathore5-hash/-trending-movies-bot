package `in`.cinepulse.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import `in`.cinepulse.app.data.*
import `in`.cinepulse.app.ui.theme.*
import kotlinx.coroutines.delay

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

    if (isLoading && feed == null) {
        Box(modifier = Modifier.fillMaxSize().background(CineBg), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = CineCrimson)
                Text("Loading India's Top OTT Picks...", color = CineMuted, fontSize = 14.sp)
            }
        }
        return
    }

    if (errorMessage != null && feed == null) {
        Box(modifier = Modifier.fillMaxSize().background(CineBg).padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.WifiOff, contentDescription = null, tint = CineCrimson, modifier = Modifier.size(48.dp))
                Text("Couldn't connect to CinePulse", color = CineText, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(errorMessage, color = CineMuted, fontSize = 13.sp)
                Button(onClick = onRefresh, colors = ButtonDefaults.buttonColors(containerColor = CineCrimson)) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Try Again")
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

    val filteredHero = remember(safeFeed, selectedCategory) {
        val base = safeFeed.heroItems.filter {
            when (selectedCategory) {
                PageCategory.MOVIES -> it.mediaType != "tv"
                PageCategory.TV, PageCategory.WEB_SERIES -> it.mediaType == "tv"
                PageCategory.ALL -> true
            }
        }
        if (base.isNotEmpty()) base.take(5) else safeFeed.heroItems.take(5)
    }

    val visibleRows = remember(safeFeed, selectedCategory, selectedOtt, selectedMood) {
        val hasFilters = selectedOtt.isNotEmpty() || selectedMood.isNotEmpty()
        safeFeed.rows.mapNotNull { row ->
            if (row.type == "free") {
                if (selectedCategory == PageCategory.TV || selectedCategory == PageCategory.WEB_SERIES) return@mapNotNull null
                if ((selectedOtt.isNotEmpty() && selectedOtt != "free") || selectedMood.isNotEmpty()) return@mapNotNull null
                row to emptyList<MovieItem>()
            } else {
                if (selectedCategory == PageCategory.WEB_SERIES && !row.series) return@mapNotNull null
                var list = (safeFeed.rowData[row.key] ?: emptyList()).filter { matchesItem(it, row.key) }
                if (row.type == "top10") list = list.take(10)
                val minReq = if (row.type == "top10" || hasFilters) 1 else 5
                if (list.size >= minReq) row to list else null
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(CineBg)) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                // Branded Header + Category Filter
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
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)) { append("CINE") }
                                    withStyle(SpanStyle(color = CineCrimson, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)) { append("PULSE") }
                                },
                                fontSize = 22.sp
                            )
                            Surface(
                                color = CineSurface,
                                shape = RoundedCornerShape(99.dp),
                                border = BorderStroke(1.dp, CineBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = CineGold, modifier = Modifier.size(13.dp))
                                    Text("India OTT Guide", color = CineText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PageCategory.entries) { cat ->
                                val active = selectedCategory == cat
                                FilterChip(
                                    selected = active,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(cat.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CineCrimson,
                                        selectedLabelColor = Color.White,
                                        containerColor = CineSurface,
                                        labelColor = CineMuted
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = active,
                                        borderColor = CineBorder,
                                        selectedBorderColor = CineCrimson
                                    )
                                )
                            }
                        }
                    }
                }

                // 5-Slide Auto-Scrolling Hero Spotlight Carousel
                if (filteredHero.isNotEmpty()) {
                    item(key = "hero") {
                        HeroCarousel(
                            items = filteredHero,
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
                                Text("Mood:", color = CineGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            items(safeFeed.moodFilters, key = { it.slug }) { mood ->
                                val active = selectedMood == mood.slug
                                Surface(
                                    onClick = { selectedMood = if (active) "" else mood.slug },
                                    shape = RoundedCornerShape(99.dp),
                                    color = if (active) CineGold.copy(alpha = 0.22f) else Color(0x0DFFFFFF),
                                    border = BorderStroke(1.dp, if (active) CineGold else CineBorder)
                                ) {
                                    Text(
                                        text = mood.label,
                                        color = if (active) Color.White else CineMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Active filter clear strip
                if (selectedOtt.isNotEmpty() || selectedMood.isNotEmpty()) {
                    item(key = "active_filter_bar") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Filtered view active", color = CineMuted, fontSize = 12.sp)
                            TextButton(onClick = { selectedOtt = ""; selectedMood = "" }) {
                                Text("Reset Filters", color = CineCrimson, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Category Carousels
                items(visibleRows, key = { it.first.key }) { (row, movies) ->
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
                            movies = movies,
                            watchlistKeys = watchlistKeys,
                            onMovieClick = onMovieClick,
                            onToggleWatchlist = onToggleWatchlist
                        )
                    } else {
                        StandardMovieRow(
                            title = row.title,
                            movies = movies,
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
                                colors = ButtonDefaults.buttonColors(containerColor = CineCrimson)
                            ) {
                                Text("Reset Filters")
                            }
                        }
                    }
                }
            }
        }

        // Surprise Me Floating Action Button
        ExtendedFloatingActionButton(
            onClick = {
                val pool = visibleRows
                    .filter { it.first.type != "free" }
                    .flatMap { it.second }
                    .distinctBy { it.uniqueKey }
                val highRated = pool.filter { (it.imdbRating ?: 0.0) >= 7.0 }
                val pick = (if (highRated.size >= 3) highRated else pool).randomOrNull()
                if (pick != null) onSurprisePick(pick)
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp),
            containerColor = CineCrimson,
            contentColor = Color.White,
            icon = { Icon(Icons.Filled.Casino, contentDescription = "Surprise Me") },
            text = { Text("Surprise Me", fontWeight = FontWeight.Bold) }
        )
    }
}

@Composable
private fun OttPill(label: String, selected: Boolean, gold: Boolean = false, onClick: () -> Unit) {
    val bg = when {
        selected && gold -> CineGold
        selected -> CineCrimson
        else -> CineSurface
    }
    val fg = when {
        selected && gold -> CineBg
        selected -> Color.White
        else -> CineText
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(99.dp),
        color = bg,
        border = BorderStroke(1.dp, if (selected) bg else CineBorder)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun HeroCarousel(
    items: List<MovieItem>,
    watchlistKeys: Set<String>,
    onMovieClick: (MovieItem) -> Unit,
    onWatchTrailer: (MovieItem) -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { items.size })

    LaunchedEffect(items.size) {
        if (items.size > 1) {
            while (true) {
                delay(6500)
                val next = (pagerState.currentPage + 1) % items.size
                pagerState.animateScrollToPage(next)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, CineBorder, RoundedCornerShape(16.dp))
    ) {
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
                                colors = listOf(Color(0x33121212), Color(0xAA121212), Color(0xF5121212))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Surface(color = CineCrimson, shape = RoundedCornerShape(4.dp)) {
                        val yr = if (movie.releaseYear.isNotBlank()) " • NEW ${movie.releaseYear}" else ""
                        Text(
                            text = "#${page + 1} TRENDING$yr",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (movie.imdbRating != null) {
                            Text("★ ${String.format("%.1f", movie.imdbRating)}", color = CineGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        if (movie.genreList.isNotEmpty()) {
                            Text(
                                movie.genreList.take(2).joinToString(" • "),
                                color = Color(0xFFD4D4D8),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (movie.primaryProvider.isNotBlank()) {
                            Surface(color = Color(0x33FFFFFF), shape = RoundedCornerShape(99.dp)) {
                                Text(
                                    text = movie.primaryProvider,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { if (movie.trailerYoutubeKey.isNotBlank()) onWatchTrailer(movie) else onMovieClick(movie) },
                            colors = ButtonDefaults.buttonColors(containerColor = CineCrimson),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (movie.trailerYoutubeKey.isNotBlank()) "Trailer" else "Explore", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = { onMovieClick(movie) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            border = BorderStroke(1.dp, Color(0x55FFFFFF)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Details", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                        IconButton(
                            onClick = { onToggleWatchlist(movie) },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (saved) CineGold else Color(0x33FFFFFF))
                        ) {
                            Icon(
                                imageVector = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = "Save to My List",
                                tint = if (saved) CineBg else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // 5-Slide Progress Indicators
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            repeat(items.size) { idx ->
                val active = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .width(if (active) 24.dp else 10.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (active) CineCrimson else Color(0x66FFFFFF))
                )
            }
        }
    }
}

@Composable
private fun Top10Row(
    title: String,
    movies: List<MovieItem>,
    watchlistKeys: Set<String>,
    onMovieClick: (MovieItem) -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit
) {
    Column(modifier = Modifier.padding(top = 14.dp)) {
        Text(
            text = title,
            color = CineText,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(movies, key = { i, m -> "t10-${i}-${m.uniqueKey}" }) { index, movie ->
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "${index + 1}",
                        color = Color(0xFF4A4A52),
                        fontSize = 68.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(end = 2.dp, bottom = 18.dp)
                    )
                    MoviePosterCard(
                        movie = movie,
                        isSaved = watchlistKeys.contains(movie.uniqueKey),
                        onClick = { onMovieClick(movie) },
                        onToggleWatchlist = { onToggleWatchlist(movie) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StandardMovieRow(
    title: String,
    movies: List<MovieItem>,
    watchlistKeys: Set<String>,
    onMovieClick: (MovieItem) -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit
) {
    Column(modifier = Modifier.padding(top = 14.dp)) {
        Text(
            text = title,
            color = CineText,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(movies, key = { "$title-${it.uniqueKey}" }) { movie ->
                MoviePosterCard(
                    movie = movie,
                    isSaved = watchlistKeys.contains(movie.uniqueKey),
                    onClick = { onMovieClick(movie) },
                    onToggleWatchlist = { onToggleWatchlist(movie) }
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
    modifier: Modifier = Modifier
) {
    val countdown = remember(movie.releaseDate) { movie.comingSoonCountdown() }
    Column(
        modifier = modifier
            .width(126.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(CineSurface)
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
                    color = Color(0xDD0C1826),
                    shape = RoundedCornerShape(5.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                ) {
                    Text(countdown, color = CineCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }
            } else if (movie.imdbRating != null) {
                Surface(
                    color = Color(0xBF000000),
                    shape = RoundedCornerShape(5.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                ) {
                    Text(
                        text = "★ ${String.format("%.1f", movie.imdbRating)}",
                        color = CineGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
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
                    .background(if (isSaved) CineGold else Color(0xAA121212))
                    .clickable(onClick = onToggleWatchlist),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = "Save",
                    tint = if (isSaved) CineBg else Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }

            // Bottom OTT Provider chip
            if (movie.primaryProvider.isNotBlank()) {
                Surface(
                    color = Color(0xCC000000),
                    shape = RoundedCornerShape(99.dp),
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                ) {
                    Text(
                        text = movie.primaryProvider,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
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
            fontWeight = FontWeight.Medium,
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

    Column(modifier = Modifier.padding(top = 16.dp)) {
        Text(
            text = title,
            color = CineText,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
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
                    color = if (active) CineCrimson else CineSurface2
                ) {
                    Text(
                        text = lang,
                        color = if (active) Color.White else CineMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shown, key = { it.youtubeVideoId }) { fm ->
                Column(
                    modifier = Modifier
                        .width(220.dp)
                        .clickable { onFreeClick(fm) }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CineSurface)
                    ) {
                        AsyncImage(
                            model = fm.thumbnailUrl,
                            contentDescription = fm.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            color = CineGreen,
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                        ) {
                            Text("FREE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(CineCrimson.copy(alpha = 0.9f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Watch", tint = Color.White)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(fm.title, color = CineText, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${fm.language} • ${fm.channelName}", color = CineMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
