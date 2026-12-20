package `in`.cinepulse.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.cinepulse.app.data.CinePulseApi
import `in`.cinepulse.app.data.MovieItem
import `in`.cinepulse.app.ui.components.NeonBeamBox
import `in`.cinepulse.app.ui.components.NeonPalettes
import `in`.cinepulse.app.ui.components.SciFiBackdrop
import `in`.cinepulse.app.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(
    watchlistKeys: Set<String>,
    onMovieClick: (MovieItem) -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    val quickChips = listOf("Avengers", "Dune", "Spider-Man", "Pushpa", "Mirzapur", "Interstellar", "Anime")

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            results = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(320)
        results = try {
            CinePulseApi.searchGlobal(q)
        } catch (_: Exception) {
            emptyList()
        }
        isSearching = false
    }

    SciFiBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Text("GLOBAL SCANNER", color = CineCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp)
            Text("Search Anything Worldwide", color = CineText, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
            Text("Movies, Indian Web Series, K-Dramas, Actors & OTT Links", color = CineMuted, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))

            // Dual-Beam Running Neon Search Bar!
            NeonBeamBox(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                canalWidth = 2.5.dp,
                palette = NeonPalettes.CyberCyan,
                dualBeam = true,
                innerBackground = CineSurface
            ) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Try Pushpa, Avengers, Interstellar...", color = CineMuted, fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = CineCyan) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear", tint = CineCyan)
                            }
                        }
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = CineText,
                        unfocusedTextColor = CineText,
                        cursorColor = CineCyan
                    )
                )
            }

            Spacer(Modifier.height(14.dp))

            if (query.trim().length < 2) {
                Text("POPULAR QUERIES", color = CineCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(quickChips) { chip ->
                        Surface(
                            onClick = { query = chip },
                            shape = RoundedCornerShape(99.dp),
                            color = CineSurface,
                            border = BorderStroke(1.dp, Color(0x4438BDF8))
                        ) {
                            Text(chip, color = CineText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
                        }
                    }
                }
                Spacer(Modifier.height(34.dp))
                NeonBeamBox(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    canalWidth = 2.dp,
                    palette = NeonPalettes.VioletSeries,
                    innerBackground = Color(0xDD0D1322)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Public, contentDescription = null, tint = CineCyan, modifier = Modifier.size(46.dp))
                        Text("Live Global TMDb + India OTT Search", color = CineText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, textAlign = TextAlign.Center)
                        Text(
                            "Type at least 2 letters to scan millions of titles with real-time Indian streaming links.",
                            color = CineMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                    }
                }
            } else if (isSearching) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CineCyan)
                }
            } else if (results.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No matches found for \"$query\"", color = CineMuted, fontSize = 14.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(results, key = { _, it -> it.uniqueKey }) { idx, movie ->
                        MoviePosterCard(
                            movie = movie,
                            isSaved = watchlistKeys.contains(movie.uniqueKey),
                            onClick = { onMovieClick(movie) },
                            onToggleWatchlist = { onToggleWatchlist(movie) },
                            modifier = Modifier.fillMaxWidth(),
                            palette = if (idx % 2 == 0) NeonPalettes.CyberCyan else NeonPalettes.VioletSeries,
                            phaseOffset = (idx * 59f) % 360f
                        )
                    }
                }
            }
        }
    }
}
