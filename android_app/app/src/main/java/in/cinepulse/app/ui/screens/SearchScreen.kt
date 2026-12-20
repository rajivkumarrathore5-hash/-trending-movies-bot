package `in`.cinepulse.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.cinepulse.app.data.CinePulseApi
import `in`.cinepulse.app.data.MovieItem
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CineBg)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Text("Search Anything Worldwide", color = CineText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text("Movies, Indian Web Series, K-Dramas, Actors & OTT Links", color = CineMuted, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Try Pushpa, Avengers, Interstellar...", color = CineMuted) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = CineMuted) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear", tint = CineMuted)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CineCrimson,
                unfocusedBorderColor = CineBorder,
                focusedContainerColor = CineSurface,
                unfocusedContainerColor = CineSurface,
                focusedTextColor = CineText,
                unfocusedTextColor = CineText
            )
        )

        Spacer(Modifier.height(12.dp))

        if (query.trim().length < 2) {
            Text("Popular Searches", color = CineGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quickChips) { chip ->
                    Surface(
                        onClick = { query = chip },
                        shape = RoundedCornerShape(99.dp),
                        color = CineSurface,
                        border = BorderStroke(1.dp, CineBorder)
                    ) {
                        Text(chip, color = CineText, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
                    }
                }
            }
            Spacer(Modifier.height(36.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Public, contentDescription = null, tint = CineCrimson.copy(alpha = 0.7f), modifier = Modifier.size(44.dp))
                Text("Live Global TMDb + India OTT Search", color = CineText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text("Type at least 2 letters to search millions of titles with Indian streaming availability.", color = CineMuted, fontSize = 12.sp)
            }
        } else if (isSearching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CineCrimson)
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
                items(results, key = { it.uniqueKey }) { movie ->
                    MoviePosterCard(
                        movie = movie,
                        isSaved = watchlistKeys.contains(movie.uniqueKey),
                        onClick = { onMovieClick(movie) },
                        onToggleWatchlist = { onToggleWatchlist(movie) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
