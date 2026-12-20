package `in`.cinepulse.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.cinepulse.app.ui.theme.*
import kotlin.math.hypot

/**
 * Shared single GPU animation clock (0f..360f at 3.2s linear infinite — exact KidsShortsFactory cadence).
 * Read strictly inside the Compose draw phase so scrolling stays silky 60/120fps with zero recompositions!
 */
val LocalNeonBeamAngle = staticCompositionLocalOf<State<Float>> {
    mutableFloatStateOf(0f)
}

@Composable
fun ProvideNeonBeamClock(content: @Composable () -> Unit) {
    val transition = rememberInfiniteTransition(label = "scifi_neon_clock")
    val angle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scifi_neon_angle"
    )
    CompositionLocalProvider(LocalNeonBeamAngle provides angle) {
        content()
    }
}

/**
 * Predefined Sci-Fi laser beam color themes matching KidsShortsFactory stage palettes.
 */
data class NeonBeamPalette(
    val tail: Color,
    val core: Color,
    val secondaryTail: Color = tail,
    val secondaryCore: Color = core
)

object NeonPalettes {
    val CyberCyan = NeonBeamPalette(
        tail = Color(0xFF06B6D4),
        core = Color(0xFF38BDF8),
        secondaryTail = Color(0xFF8B5CF6),
        secondaryCore = Color(0xFFD946EF)
    )
    val HeroDual = NeonBeamPalette(
        tail = Color(0xFF06B6D4),
        core = Color(0xFF00E5FF),
        secondaryTail = Color(0xFFFF1E56),
        secondaryCore = Color(0xFFD946EF)
    )
    val GoldTop10 = NeonBeamPalette(
        tail = Color(0xFFF59E0B),
        core = Color(0xFFFBBF24),
        secondaryTail = Color(0xFF06B6D4),
        secondaryCore = Color(0xFF38BDF8)
    )
    val VioletSeries = NeonBeamPalette(
        tail = Color(0xFF8B5CF6),
        core = Color(0xFFD946EF),
        secondaryTail = Color(0xFF06B6D4),
        secondaryCore = Color(0xFF38BDF8)
    )
    val EmeraldFree = NeonBeamPalette(
        tail = Color(0xFF10B981),
        core = Color(0xFF34D399),
        secondaryTail = Color(0xFF06B6D4),
        secondaryCore = Color(0xFF38BDF8)
    )
    val CrimsonPulse = NeonBeamPalette(
        tail = Color(0xFFDC143C),
        core = Color(0xFFFF4D79),
        secondaryTail = Color(0xFFF59E0B),
        secondaryCore = Color(0xFFFBBF24)
    )
}

/**
 * Sci-Fi Cosmic Backdrop with subtle ambient cyan/violet nebula glows and faint futuristic HUD grid lines.
 */
@Composable
fun SciFiBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CineBg)
            .drawBehind {
                // Top-left electric violet ambient nebula
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x248B5CF6), Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.08f),
                        radius = size.width * 0.85f
                    ),
                    radius = size.width * 0.85f,
                    center = Offset(size.width * 0.12f, size.height * 0.08f)
                )
                // Top-right cyber cyan ambient nebula
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x2006B6D4), Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.24f),
                        radius = size.width * 0.80f
                    ),
                    radius = size.width * 0.80f,
                    center = Offset(size.width * 0.92f, size.height * 0.24f)
                )
                // Bottom subtle crimson/magenta glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x16FF1E56), Color.Transparent),
                        center = Offset(size.width * 0.75f, size.height * 0.88f),
                        radius = size.width * 0.75f
                    ),
                    radius = size.width * 0.75f,
                    center = Offset(size.width * 0.75f, size.height * 0.88f)
                )

                // Ultra-subtle futuristic cyber HUD grid
                val gridStep = 44.dp.toPx()
                val gridColor = Color(0x0938BDF8)
                var x = 0f
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += gridStep
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += gridStep
                }
            }
    ) {
        content()
    }
}

/**
 * KidsShortsFactory-style Neon Running Laser Beam Box!
 *
 * Exact 3-layer canal architecture:
 *  1. Outer crisp rim + clipped canal track
 *  2. Rotating sweep-gradient neon laser beam with white-hot leading tip (`#FFFFFF`) strictly inside the canal
 *  3. Opaque dark inner frame (`innerBackground`) inset by `canalWidth` so ZERO light leaks into card content!
 *
 * Zero per-frame allocations & zero recompositions — runs at 60/120fps across LazyRows and LazyGrids.
 */
@Composable
fun NeonBeamBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    canalWidth: Dp = 2.2.dp,
    palette: NeonBeamPalette = NeonPalettes.CyberCyan,
    dualBeam: Boolean = false,
    phaseOffset: Float = 0f,
    innerBackground: Color = CineSurface,
    trackBaseColor: Color = Color(0xFF141E33),
    content: @Composable BoxScope.() -> Unit
) {
    val angleState = LocalNeonBeamAngle.current
    val outerShape = RoundedCornerShape(cornerRadius)
    val innerRadius = (cornerRadius - canalWidth).coerceAtLeast(2.dp)
    val innerShape = RoundedCornerShape(innerRadius)

    Box(
        propagateMinConstraints = true,
        modifier = modifier
            .clip(outerShape)
            .background(trackBaseColor)
            .drawWithCache {
                val center = Offset(size.width / 2f, size.height / 2f)
                val diagonal = hypot(size.width, size.height)
                val beamBrush = if (dualBeam) {
                    Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.24f to Color.Transparent,
                            0.36f to palette.tail.copy(alpha = 0.78f),
                            0.45f to palette.core,
                            0.485f to Color.White,
                            0.50f to Color.Transparent,
                            0.74f to Color.Transparent,
                            0.86f to palette.secondaryTail.copy(alpha = 0.78f),
                            0.95f to palette.secondaryCore,
                            0.985f to Color.White,
                            1.00f to Color.Transparent
                        ),
                        center = center
                    )
                } else {
                    Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.62f to Color.Transparent,
                            0.78f to palette.tail.copy(alpha = 0.75f),
                            0.91f to palette.core,
                            0.975f to Color.White,
                            1.00f to Color.Transparent
                        ),
                        center = center
                    )
                }

                onDrawBehind {
                    val deg = (angleState.value + phaseOffset) % 360f
                    rotate(degrees = deg, pivot = center) {
                        drawCircle(
                            brush = beamBrush,
                            radius = diagonal,
                            center = center
                        )
                    }
                }
            }
            .border(0.75.dp, Color(0x2EFFFFFF), outerShape)
            .padding(canalWidth)
    ) {
        Box(
            modifier = Modifier
                .clip(innerShape)
                .background(innerBackground)
                .border(0.6.dp, Color(0x22FFFFFF), innerShape)
        ) {
            content()
        }
    }
}

/**
 * Futuristic section heading with a glowing vertical neon indicator pill.
 */
@Composable
fun SciFiSectionHeader(
    title: String,
    accentColor: Color = CineCyan,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.5.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White, accentColor, accentColor.copy(alpha = 0.4f))
                    )
                )
        )
        Text(
            text = title,
            color = CineText,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.3.sp
        )
    }
}

/**
 * Glowing neon hairline divider (Cyan -> Violet -> Crimson).
 */
@Composable
fun NeonGlowDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.5.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        CineCyan.copy(alpha = 0.85f),
                        CineViolet.copy(alpha = 0.90f),
                        CineCrimson.copy(alpha = 0.85f),
                        Color.Transparent
                    )
                )
            )
    )
}
