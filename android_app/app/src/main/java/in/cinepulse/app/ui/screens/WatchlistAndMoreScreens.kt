package `in`.cinepulse.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.cinepulse.app.BuildConfig
import `in`.cinepulse.app.data.CinePulseApi
import `in`.cinepulse.app.data.MovieItem
import `in`.cinepulse.app.ui.components.*
import `in`.cinepulse.app.ui.theme.*

@Composable
fun WatchlistScreen(
    watchlist: List<MovieItem>,
    onMovieClick: (MovieItem) -> Unit,
    onToggleWatchlist: (MovieItem) -> Unit,
    onShareWatchlist: () -> Unit,
    onClearWatchlist: () -> Unit
) {
    SciFiBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                    Text("PERSONAL VAULT", color = CineGold, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp)
                    Text("My Watchlist", color = CineText, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${watchlist.size} saved on this device", color = CineMuted, fontSize = 12.sp)
                }
                if (watchlist.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            onClick = onShareWatchlist,
                            color = CineGreen.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(99.dp),
                            border = BorderStroke(1.dp, CineMint)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, tint = CineMint, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Share List", color = CineMint, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                            }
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
                    NeonBeamBox(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp,
                        canalWidth = 2.4.dp,
                        palette = NeonPalettes.GoldTop10,
                        dualBeam = true,
                        innerBackground = CineSurface
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.BookmarkBorder, contentDescription = null, tint = CineGold, modifier = Modifier.size(48.dp))
                            Text("Your Watchlist is Empty", color = CineText, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            Text(
                                "Tap the bookmark icon on any movie or web series to lock it into your weekend vault.",
                                color = CineMuted,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                lineHeight = 19.sp
                            )
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(watchlist, key = { _, it -> it.uniqueKey }) { idx, movie ->
                        MoviePosterCard(
                            movie = movie,
                            isSaved = true,
                            onClick = { onMovieClick(movie) },
                            onToggleWatchlist = { onToggleWatchlist(movie) },
                            modifier = Modifier.fillMaxWidth(),
                            palette = NeonPalettes.GoldTop10,
                            phaseOffset = (idx * 51f) % 360f
                        )
                    }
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
    SciFiBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column {
                Text("COMMAND CENTER", color = CineCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp)
                Text("About CinePulse", color = CineText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }

            // Creator Card with Dual-Beam Running Neon Laser Border!
            NeonBeamBox(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                canalWidth = 2.6.dp,
                palette = NeonPalettes.HeroDual,
                dualBeam = true,
                innerBackground = CineSurface
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(CineCyan, CineViolet, CineCrimson)))
                            .border(1.5.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("RK", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    }
                    Column {
                        Text("Rajiv Kumar", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        Text("Creator & Lead Engineer • CinePulse", color = CineTextSoft, fontSize = 12.sp)
                        if (!lastUpdated.isNullOrBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text("⚡ Matrix synced: ${lastUpdated.take(10)}", color = CineCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Actions & Ecosystem Tiles with Running Neon Laser Borders!
            MoreLinkTile(
                icon = Icons.Filled.Share,
                tint = CineMint,
                palette = NeonPalettes.EmeraldFree,
                phaseOffset = 0f,
                title = "Share CinePulse with Friends",
                subtitle = "Send India's OTT movie guide on WhatsApp",
                onClick = onShareApp
            )
            MoreLinkTile(
                icon = Icons.Filled.Public,
                tint = CineCyan,
                palette = NeonPalettes.CyberCyan,
                phaseOffset = 60f,
                title = "Open CinePulse Website",
                subtitle = CinePulseApi.BASE_URL,
                onClick = { onOpenUrl(CinePulseApi.BASE_URL) }
            )
            MoreLinkTile(
                icon = Icons.Filled.AutoAwesome,
                tint = CineGold,
                palette = NeonPalettes.GoldTop10,
                phaseOffset = 120f,
                title = "Kids Shorts Studio",
                subtitle = "Autonomous AI Shorts & Mythological Stories",
                onClick = { onOpenUrl("https://kids-shorts-factory.vercel.app") }
            )
            MoreLinkTile(
                icon = Icons.Filled.School,
                tint = CineMagenta,
                palette = NeonPalettes.VioletSeries,
                phaseOffset = 180f,
                title = "ClassDesk Coaching SaaS",
                subtitle = "Coaching Center & Tuition Management for India",
                onClick = { onOpenUrl("https://class-desk-steel.vercel.app") }
            )
            MoreLinkTile(
                icon = Icons.Filled.Email,
                tint = CineSky,
                palette = NeonPalettes.CyberCyan,
                phaseOffset = 240f,
                title = "Contact Developer",
                subtitle = "rajivkumarrathore@gmail.com",
                onClick = { onOpenUrl("mailto:rajivkumarrathore@gmail.com?subject=CinePulse%20Android%20App") }
            )
            MoreLinkTile(
                icon = Icons.Filled.Policy,
                tint = CineCrimson,
                palette = NeonPalettes.CrimsonPulse,
                phaseOffset = 300f,
                title = "Privacy Policy",
                subtitle = "No login required • Zero personal data collected",
                onClick = { onOpenUrl(CinePulseApi.PRIVACY_POLICY_URL) }
            )

            // Required TMDb API Attribution for Google Play Store Compliance
            Surface(
                color = CineSurface.copy(alpha = 0.85f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0x2838BDF8)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("CinePulse Sci-Fi Edition v${BuildConfig.VERSION_NAME}", color = CineCyan, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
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
}

@Composable
private fun MoreLinkTile(
    icon: ImageVector,
    tint: Color,
    palette: NeonBeamPalette,
    phaseOffset: Float,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    NeonBeamBox(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 14.dp,
        canalWidth = 1.7.dp,
        palette = palette,
        phaseOffset = phaseOffset,
        innerBackground = CineSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.14f))
                    .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = CineMuted, fontSize = 12.sp)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = CineCyan)
        }
    }
}
