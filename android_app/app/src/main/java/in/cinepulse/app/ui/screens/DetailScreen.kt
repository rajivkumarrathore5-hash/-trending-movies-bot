package `in`.cinepulse.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import `in`.cinepulse.app.ui.theme.*

@Composable
fun DetailScreen(
    initialMovie: MovieItem,
    isSaved: Boolean,
    ottSearchUrls: Map<String, String>,
    onBack: () -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit,
    onOpenUrl: (String) -> Unit,
    onShareMovie: (MovieItem) -> Unit
) {
    var movie by remember(initialMovie.uniqueKey) { mutableStateOf(initialMovie) }
    var isHydrating by remember(initialMovie.uniqueKey) { mutableStateOf(false) }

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CineBg)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp)
    ) {
        // Backdrop Hero with Back Button
        Box(modifier = Modifier.fillMaxWidth().height(290.dp)) {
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
                            colors = listOf(Color(0x88121212), Color(0x55121212), CineBg)
                        )
                    )
            )
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(12.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xAA121212))
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(movie.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 30.sp)
            if (movie.tagline.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("\"${movie.tagline}\"", color = CineMuted, fontSize = 13.sp, fontStyle = FontStyle.Italic)
            }

            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (movie.imdbRating != null) {
                    Text("★ ${String.format("%.1f", movie.imdbRating)} IMDb", color = CineGold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                if (movie.releaseYear.isNotBlank()) Text(movie.releaseYear, color = Color(0xFFD4D4D8), fontSize = 13.sp)
                if (movie.formattedRuntime.isNotBlank()) Text(movie.formattedRuntime, color = Color(0xFFD4D4D8), fontSize = 13.sp)
                if (movie.certification.isNotBlank()) {
                    Surface(
                        color = CineGold.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, CineGold.copy(alpha = 0.5f))
                    ) {
                        Text(movie.certification, color = CineGold, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
                if (movie.language.isNotBlank()) {
                    Surface(color = CineSurface2, shape = RoundedCornerShape(4.dp)) {
                        Text(movie.language.uppercase(), color = CineText, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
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
                            border = BorderStroke(1.dp, CineBorder)
                        ) {
                            Text(g, color = Color(0xFFD4D4D8), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                        }
                    }
                }
            }

            if (movie.director.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "${if (movie.mediaType == "tv") "Created by" else "Directed by"}: ${movie.director}",
                    color = Color(0xFFD4D4D8),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(14.dp))

            // Primary Action Buttons
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (movie.trailerYoutubeKey.isNotBlank()) {
                    Button(
                        onClick = { onOpenUrl("https://www.youtube.com/watch?v=${movie.trailerYoutubeKey}") },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = CineCrimson),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Watch Trailer", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
                OutlinedButton(
                    onClick = { onToggleWatchlist(movie) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isSaved) CineGold.copy(alpha = 0.16f) else Color.Transparent,
                        contentColor = if (isSaved) CineGold else Color.White
                    ),
                    border = BorderStroke(1.dp, if (isSaved) CineGold else CineBorder),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isSaved) "In My List" else "My List", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
                IconButton(
                    onClick = { onShareMovie(movie) },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x2822C55E))
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "Share", tint = CineGreen)
                }
            }

            // Where to Watch in India
            Spacer(Modifier.height(18.dp))
            Surface(
                color = CineSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("WHERE TO WATCH IN INDIA", color = CineMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Spacer(Modifier.height(8.dp))
                    if (movie.providerList.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(movie.providerList) { prov ->
                                val isTheatre = prov == "In Theatres"
                                Button(
                                    onClick = { onOpenUrl(CinePulseApi.buildOttUrl(prov, movie.title, ottSearchUrls)) },
                                    colors = ButtonDefaults.buttonColors(containerColor = CineSurface2, contentColor = Color.White),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isTheatre) Icons.Filled.ConfirmationNumber else Icons.Filled.LiveTv,
                                        contentDescription = null,
                                        tint = if (isTheatre) CineGold else CineCrimson,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isTheatre) "Book on BookMyShow" else prov, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    } else if (isHydrating) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CineCrimson)
                            Text("Checking India OTT providers...", color = CineMuted, fontSize = 12.sp)
                        }
                    } else {
                        Text("Streaming details for India are being updated. Save to My List to track!", color = CineMuted, fontSize = 13.sp)
                    }
                }
            }

            // Storyline
            Spacer(Modifier.height(18.dp))
            Text("Storyline", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(movie.overview.ifBlank { "No overview available." }, color = Color(0xFFD4D4D8), fontSize = 14.sp, lineHeight = 22.sp)

            // Top Cast Carousel
            if (cast.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text("Top Cast", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(cast) { person ->
                        Column(
                            modifier = Modifier.width(88.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (person.photo.isNotBlank()) {
                                AsyncImage(
                                    model = person.photo,
                                    contentDescription = person.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, CineBorder, CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(CineSurface2),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(person.name.take(1), color = CineGold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(person.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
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
