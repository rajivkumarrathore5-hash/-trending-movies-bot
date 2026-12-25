package `in`.cinepulse.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import `in`.cinepulse.app.data.CinePulseApi
import `in`.cinepulse.app.data.MovieItem
import `in`.cinepulse.app.ui.components.*
import `in`.cinepulse.app.ui.theme.*

@Composable
fun DetailScreen(
    initialMovie: MovieItem,
    isSaved: Boolean,
    ottSearchUrls: Map<String, String>,
    onBack: () -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenOttPlatform: (String, String, String) -> Unit,
    onCopyTitle: (String) -> Unit,
    onShareMovie: (MovieItem) -> Unit
) {
    var movie by remember(initialMovie.uniqueKey) { mutableStateOf(initialMovie) }
    var isHydrating by remember(initialMovie.uniqueKey) { mutableStateOf(false) }
    var directWatchLinks by remember(initialMovie.uniqueKey) { mutableStateOf<Map<String, String>>(emptyMap()) }

    // Fetch exact direct OTT title deep links (e.g. netflix.com/title/..., app.primevideo.com/detail?gti=...)
    LaunchedEffect(initialMovie.uniqueKey, initialMovie.title) {
        if (movie.tmdbId > 0 && movie.title.isNotBlank()) {
            directWatchLinks = CinePulseApi.fetchDirectWatchLinks(movie.mediaType, movie.tmdbId, movie.title)
        }
    }

    // Live enrich Cast, Director, Runtime, Certification, Providers & Trailer
    LaunchedEffect(initialMovie.uniqueKey) {
        if (movie.isLiveSearch || (movie.castJson.isBlank() && movie.director.isBlank()) || movie.trailerYoutubeKey.isBlank()) {
            isHydrating = true
            val rich = CinePulseApi.fetchRichDetail(movie.mediaType, movie.tmdbId)
            if (rich != null) {
                movie = movie.copy(
                    posterUrl = rich.posterUrl.ifBlank { movie.posterUrl },
                    backdropUrl = rich.backdropUrl.ifBlank { movie.backdropUrl },
                    imdbRating = rich.imdbRating ?: movie.imdbRating,
                    overview = rich.overview.ifBlank { movie.overview },
                    genres = rich.genres.ifBlank { movie.genres },
                    trailerYoutubeKey = rich.trailerYoutubeKey.ifBlank { movie.trailerYoutubeKey },
                    watchProvider = rich.watchProvider.ifBlank { movie.watchProvider },
                    runtime = rich.runtime ?: movie.runtime,
                    castJson = rich.castJson.ifBlank { movie.castJson },
                    director = rich.director.ifBlank { movie.director },
                    certification = rich.certification.ifBlank { movie.certification },
                    tagline = rich.tagline.ifBlank { movie.tagline },
                    voteCount = rich.voteCount ?: movie.voteCount,
                    isLiveSearch = false
                )
            }
            isHydrating = false
        }
    }

    val cast = remember(movie.castJson) { movie.parsedCast() }

    SciFiBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 40.dp)
        ) {
            // Backdrop Hero with Neon-Rimmed Back Button
            Box(modifier = Modifier.fillMaxWidth().height(295.dp)) {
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
                                colors = listOf(Color(0x88060913), Color(0x55060913), CineBg)
                            )
                        )
                )
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(12.dp)
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC0A1122))
                        .border(1.2.dp, CineCyan.copy(alpha = 0.75f), CircleShape)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CineCyan)
                }
            }

            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(movie.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 30.sp)
                if (movie.tagline.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("\"${movie.tagline}\"", color = CineSky, fontSize = 13.sp, fontStyle = FontStyle.Italic)
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (movie.imdbRating != null) {
                        Text("★ ${String.format("%.1f", movie.imdbRating)} IMDb", color = CineGold, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }
                    if (movie.releaseYear.isNotBlank()) Text(movie.releaseYear, color = CineTextSoft, fontSize = 13.sp)
                    if (movie.formattedRuntime.isNotBlank()) Text(movie.formattedRuntime, color = CineTextSoft, fontSize = 13.sp)
                    if (movie.certification.isNotBlank()) {
                        Surface(
                            color = CineGold.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, CineGold.copy(alpha = 0.6f))
                        ) {
                            Text(movie.certification, color = CineGold, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                    if (movie.language.isNotBlank()) {
                        Surface(
                            color = CineCyan.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(0.8.dp, CineCyan.copy(alpha = 0.5f))
                        ) {
                            Text(movie.language.uppercase(), color = CineCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }

                // Genres
                if (movie.genreList.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(movie.genreList) { g ->
                            Surface(
                                color = CineSurface,
                                shape = RoundedCornerShape(99.dp),
                                border = BorderStroke(1.dp, Color(0x448B5CF6))
                            ) {
                                Text(g, color = CineTextSoft, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                            }
                        }
                    }
                }

                if (movie.director.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "${if (movie.mediaType == "tv") "Created by" else "Directed by"}: ${movie.director}",
                        color = CineTextSoft,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Primary Action Buttons
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (movie.trailerYoutubeKey.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFF0284C7), Color(0xFF06B6D4), Color(0xFF8B5CF6))
                                    )
                                )
                                .border(1.dp, Color(0x88FFFFFF), RoundedCornerShape(10.dp))
                                .clickable { onOpenUrl("https://www.youtube.com/watch?v=${movie.trailerYoutubeKey}") },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Watch Trailer", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { onToggleWatchlist(movie) },
                        modifier = Modifier.weight(1f).height(44.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isSaved) CineGold.copy(alpha = 0.18f) else CineSurface,
                            contentColor = if (isSaved) CineGold else CineText
                        ),
                        border = BorderStroke(1.2.dp, if (isSaved) CineGold else CineCyan.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isSaved) "In My List" else "My List", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    IconButton(
                        onClick = { onShareMovie(movie) },
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CineGreen.copy(alpha = 0.18f))
                            .border(1.dp, CineMint.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "Share", tint = CineMint)
                    }
                }

                // WHERE TO WATCH IN INDIA — Single Smooth Rotating Neon Laser Box!
                Spacer(Modifier.height(18.dp))
                NeonBeamBox(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    canalWidth = 2.2.dp,
                    palette = NeonPalettes.CyberCyan,
                    dualBeam = false,
                    innerBackground = CineSurface
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(15.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Bolt, contentDescription = null, tint = CineCyan, modifier = Modifier.size(15.dp))
                                Text("WHERE TO WATCH IN INDIA", color = CineCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                            }
                            Surface(
                                onClick = { onCopyTitle(movie.title) },
                                color = CineCyan.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(99.dp),
                                border = BorderStroke(0.8.dp, CineCyan.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy title", tint = CineCyan, modifier = Modifier.size(12.dp))
                                    Text("Copy Title", color = CineCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (movie.providerList.isNotEmpty()) {
                            val hasAnyDirect = movie.providerList.any { CinePulseApi.resolveDirectOttUrl(it, directWatchLinks) != null }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(movie.providerList) { prov ->
                                    val isTheatre = prov == "In Theatres"
                                    val directUrl = if (isTheatre) null else CinePulseApi.resolveDirectOttUrl(prov, directWatchLinks)
                                    val targetUrl = directUrl ?: CinePulseApi.buildOttUrl(prov, movie.title, ottSearchUrls)
                                    Surface(
                                        onClick = {
                                            if (directUrl != null) {
                                                // Opens exact movie/show page directly inside Netflix / Prime / JioHotstar!
                                                onOpenUrl(directUrl)
                                            } else {
                                                onOpenOttPlatform(prov, movie.title, targetUrl)
                                            }
                                        },
                                        color = CineSurface2,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            width = if (directUrl != null) 1.3.dp else 1.dp,
                                            color = when {
                                                isTheatre -> CineGold.copy(alpha = 0.7f)
                                                directUrl != null -> CineMint.copy(alpha = 0.85f)
                                                else -> CineCyan.copy(alpha = 0.6f)
                                            }
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = when {
                                                    isTheatre -> Icons.Filled.ConfirmationNumber
                                                    directUrl != null -> Icons.Filled.PlayArrow
                                                    else -> Icons.Filled.LiveTv
                                                },
                                                contentDescription = null,
                                                tint = when {
                                                    isTheatre -> CineGold
                                                    directUrl != null -> CineMint
                                                    else -> CineCyan
                                                },
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(7.dp))
                                            Text(if (isTheatre) "Book on BookMyShow" else prov, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            if (directUrl != null) {
                                                Spacer(Modifier.width(5.dp))
                                                Text("DIRECT", color = CineMint, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                                            }
                                        }
                                    }
                                }
                                item {
                                    Surface(
                                        onClick = { onOpenUrl(CinePulseApi.buildGoogleWatchUrl(movie.primaryProvider, movie.title)) },
                                        color = CineSurface,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Color(0x44FFFFFF))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Filled.Search, contentDescription = null, tint = CineTextSoft, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Find Direct Link", color = CineTextSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (hasAnyDirect)
                                    "DIRECT badge jumps straight to this title inside the OTT app (no manual search needed!)."
                                else
                                    "Title auto-copies when you tap an OTT button — paste in search if the app opens Home.",
                                color = if (hasAnyDirect) CineMint.copy(alpha = 0.85f) else CineMuted,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        } else if (isHydrating) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CineCyan)
                                Text("Scanning India OTT providers...", color = CineMuted, fontSize = 12.sp)
                            }
                        } else {
                            Text("Streaming details for India are being updated. Save to My List to track!", color = CineMuted, fontSize = 13.sp)
                        }
                    }
                }

                // Storyline HUD Box
                Spacer(Modifier.height(18.dp))
                Surface(
                    color = CineSurface.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0x2838BDF8)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("STORYLINE", color = CineCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(movie.overview.ifBlank { "No overview available." }, color = CineTextSoft, fontSize = 14.sp, lineHeight = 22.sp)
                    }
                }

                // Top Cast Carousel with Glowing Neon Rings
                if (cast.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Text("TOP CAST", color = CineViolet, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(cast) { person ->
                            Column(
                                modifier = Modifier.width(88.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                val ringBrush = Brush.sweepGradient(listOf(CineCyan, CineViolet, CineMagenta, CineCyan))
                                if (person.photo.isNotBlank()) {
                                    AsyncImage(
                                        model = person.photo,
                                        contentDescription = person.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(70.dp)
                                            .clip(CircleShape)
                                            .border(2.dp, ringBrush, CircleShape)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(70.dp)
                                            .clip(CircleShape)
                                            .background(CineSurface2)
                                            .border(2.dp, ringBrush, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(person.name.take(1), color = CineCyan, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(person.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                                if (person.character.isNotBlank()) {
                                    Text(person.character, color = CineMuted, fontSize = 10.sp, maxLines = 1, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
