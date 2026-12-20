package `in`.cinepulse.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Deep Cosmic Sci-Fi Palette (inspired by KidsShortsFactory Neon Command Deck)
val CineBg = Color(0xFF060913)
val CineBgElevated = Color(0xFF0A0F1F)
val CineSurface = Color(0xFF0D1322)
val CineSurface2 = Color(0xFF151F36)

// Vibrant Neon Accents
val CineCyan = Color(0xFF00E5FF)
val CineSky = Color(0xFF38BDF8)
val CineViolet = Color(0xFF8B5CF6)
val CineMagenta = Color(0xFFD946EF)
val CineCrimson = Color(0xFFFF1E56)
val CineGold = Color(0xFFFBBF24)
val CineAmber = Color(0xFFF59E0B)
val CineGreen = Color(0xFF10B981)
val CineMint = Color(0xFF34D399)

// Crisp Futuristic Typography & Borders
val CineText = Color(0xFFF1F5F9)
val CineTextSoft = Color(0xFFCBD5E1)
val CineMuted = Color(0xFF94A3B8)
val CineBorder = Color(0x2838BDF8)
val CineBorderSubtle = Color(0x1EFFFFFF)

private val CineColorScheme = darkColorScheme(
    primary = CineCyan,
    onPrimary = Color(0xFF04101B),
    secondary = CineViolet,
    onSecondary = Color.White,
    tertiary = CineCrimson,
    onTertiary = Color.White,
    background = CineBg,
    onBackground = CineText,
    surface = CineSurface,
    onSurface = CineText,
    surfaceVariant = CineSurface2,
    onSurfaceVariant = CineMuted,
    outline = CineBorder
)

@Composable
fun CinePulseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CineColorScheme,
        content = content
    )
}
