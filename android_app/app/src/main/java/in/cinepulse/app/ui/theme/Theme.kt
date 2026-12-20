package `in`.cinepulse.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val CineBg = Color(0xFF121212)
val CineSurface = Color(0xFF1C1C1E)
val CineSurface2 = Color(0xFF262628)
val CineCrimson = Color(0xFFDC143C)
val CineGold = Color(0xFFF5C518)
val CineGreen = Color(0xFF22C55E)
val CineCyan = Color(0xFF38BDF8)
val CineText = Color(0xFFF3F3F3)
val CineMuted = Color(0xFFA3A3A8)
val CineBorder = Color(0x18FFFFFF)

private val CineColorScheme = darkColorScheme(
    primary = CineCrimson,
    onPrimary = Color.White,
    secondary = CineGold,
    onSecondary = Color(0xFF121212),
    tertiary = CineCyan,
    background = CineBg,
    onBackground = CineText,
    surface = CineSurface,
    onSurface = CineText,
    surfaceVariant = CineSurface2,
    onSurfaceVariant = CineMuted,
    outline = Color(0x28FFFFFF)
)

@Composable
fun CinePulseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CineColorScheme,
        content = content
    )
}
