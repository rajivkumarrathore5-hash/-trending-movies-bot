package `in`.cinepulse.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.cinepulse.app.BuildConfig
import `in`.cinepulse.app.data.CinePulseApi
import `in`.cinepulse.app.data.MovieItem
import `in`.cinepulse.app.ui.theme.*

@Composable
fun WatchlistScreen(
    watchlist: List<MovieItem>,
    onMovieClick: (MovieItem) -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit,
    onShareWatchlist: () -> Unit,
    onClearWatchlist: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CineBg)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("My Watchlist", color = CineText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text("${watchlist.size} saved on this device", color = CineMuted, fontSize = 12.sp)
            }
            if (watchlist.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onShareWatchlist,
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0x2822C55E), contentColor = CineGreen),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Share List", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onClearWatchlist) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Clear list", tint = CineMuted)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        if (watchlist.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.BookmarkBorder, contentDescription = null, tint = CineGold, modifier = Modifier.size(48.dp))
                    Text("Your Watchlist is empty", color = CineText, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Tap the bookmark icon on any movie or web series to save it for the weekend.", color = CineMuted, fontSize = 13.sp)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(watchlist, key = { it.uniqueKey }) { movie ->
                    MoviePosterCard(
                        movie = movie,
                        isSaved = true,
                        onClick = { onMovieClick(movie) },
                        onToggleWatchlist = { onToggleWatchlist(movie) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun MoreScreen(
    lastUpdated: String?,
    onOpenUrl: (String) -> Unit,
    onShareApp: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CineBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("About CinePulse", color = CineText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)

        // Creator Card
        Surface(
            color = CineSurface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, CineBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(CineCrimson),
                    contentAlignment = Alignment.Center
                ) {
                    Text("RK", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                }
                Column {
                    Text("Rajiv Kumar", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    Text("Creator & Lead Engineer • CinePulse", color = CineMuted, fontSize = 12.sp)
                    if (!lastUpdated.isNullOrBlank()) {
                        Text("Catalog synced: ${lastUpdated.take(10)}", color = CineGold, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Actions & Ecosystem
        MoreLinkTile(
            icon = Icons.Filled.Share,
            tint = CineGreen,
            title = "Share CinePulse with Friends",
            subtitle = "Send India's OTT movie guide on WhatsApp",
            onClick = onShareApp
        )
        MoreLinkTile(
            icon = Icons.Filled.Public,
            tint = CineCrimson,
            title = "Open CinePulse Website",
            subtitle = CinePulseApi.BASE_URL,
            onClick = { onOpenUrl(CinePulseApi.BASE_URL) }
        )
        MoreLinkTile(
            icon = Icons.Filled.AutoAwesome,
            tint = CineGold,
            title = "Kids Shorts Studio",
            subtitle = "Autonomous AI Shorts & Mythological Stories",
            onClick = { onOpenUrl("https://kids-shorts-factory.vercel.app") }
        )
        MoreLinkTile(
            icon = Icons.Filled.School,
            tint = CineGreen,
            title = "ClassDesk Coaching SaaS",
            subtitle = "Coaching Center & Tuition Management for India",
            onClick = { onOpenUrl("https://class-desk-steel.vercel.app") }
        )
        MoreLinkTile(
            icon = Icons.Filled.Email,
            tint = CineCyan,
            title = "Contact Developer",
            subtitle = "rajivkumarrathore@gmail.com",
            onClick = { onOpenUrl("mailto:rajivkumarrathore@gmail.com?subject=CinePulse%20Android%20App") }
        )
        MoreLinkTile(
            icon = Icons.Filled.Policy,
            tint = CineMuted,
            title = "Privacy Policy",
            subtitle = "No login required • Zero personal data collected",
            onClick = { onOpenUrl(CinePulseApi.PRIVACY_POLICY_URL) }
        )

        // Required TMDb API Attribution for Google Play Store Compliance
        Surface(
            color = Color(0x0DFFFFFF),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("CinePulse v${BuildConfig.VERSION_NAME}", color = CineText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(
                    "This product uses the TMDB API but is not endorsed or certified by TMDB. Streaming links redirect to official OTT platforms.",
                    color = CineMuted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun MoreLinkTile(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        color = CineSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, CineBorder),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = CineMuted, fontSize = 12.sp)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = CineMuted)
        }
    }
}
