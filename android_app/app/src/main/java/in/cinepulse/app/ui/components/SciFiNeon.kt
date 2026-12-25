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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.cinepulse.app.ui.theme.*
import kotlin.math.hypot

/**
 * Shared single GPU animation clock (0f..360f at 3.8s linear infinite).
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
            animation = tween(durationMillis = 3800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scifi_neon_angle"
    )
    CompositionLocalProvider(LocalNeonBeamAngle provides angle) {
        content()
    }
}

/**
 * Predefined Sci-Fi single-beam laser palettes matching KidsShortsFactory stage palettes.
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
        core = Color(0xFF38BDF8)
    )
    val HeroDual = NeonBeamPalette(
        tail = Color(0xFF06B6D4),
        core = Color(0xFF00E5FF)
    )
    val GoldTop10 = NeonBeamPalette(
        tail = Color(0xFFF59E0B),
        core = Color(0xFFFBBF24)
    )
    val VioletSeries = NeonBeamPalette(
        tail = Color(0xFF8B5CF6),
        core = Color(0xFFD946EF)
    )
    val EmeraldFree = NeonBeamPalette(
        tail = Color(0xFF10B981),
        core = Color(0xFF34D399)
    )
    val CrimsonPulse = NeonBeamPalette(
        tail = Color(0xFFDC143C),
        core = Color(0xFFFF4D79)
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
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x208B5CF6), Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.08f),
                        radius = size.width * 0.85f
                    ),
                    radius = size.width * 0.85f,
                    center = Offset(size.width * 0.12f, size.height * 0.08f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x1C06B6D4), Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.24f),
                        radius = size.width * 0.80f
                    ),
                    radius = size.width * 0.80f,
                    center = Offset(size.width * 0.92f, size.height * 0.24f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x14FF1E56), Color.Transparent),
                        center = Offset(size.width * 0.75f, size.height * 0.88f),
                        radius = size.width * 0.75f
                    ),
                    radius = size.width * 0.75f,
                    center = Offset(size.width * 0.75f, size.height * 0.88f)
                )

                val gridStep = 44.dp.toPx()
                val gridColor = Color(0x0838BDF8)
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
 * Single-beam Neon Running Laser Border Box (strictly 1 clean orbiting beam around the perimeter).
 * Opaque inner surface prevents any light bleed into the box content.
 */
@Composable
fun NeonBeamBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    canalWidth: Dp = 2.dp,
    palette: NeonBeamPalette = NeonPalettes.CyberCyan,
    dualBeam: Boolean = false,
    phaseOffset: Float = 0f,
    innerBackground: Color = CineSurface,
    trackBaseColor: Color = Color(0xFF131C30),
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
                // Always crisp single rotating beam unless explicitly requested
                val beamBrush = if (dualBeam) {
                    Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.28f to Color.Transparent,
                            0.39f to palette.tail.copy(alpha = 0.72f),
                            0.46f to palette.core,
                            0.488f to Color.White,
                            0.50f to Color.Transparent,
                            0.78f to Color.Transparent,
                            0.89f to palette.secondaryTail.copy(alpha = 0.72f),
                            0.96f to palette.secondaryCore,
                            0.988f to Color.White,
                            1.00f to Color.Transparent
                        ),
                        center = center
                    )
                } else {
                    Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.68f to Color.Transparent,
                            0.82f to palette.tail.copy(alpha = 0.78f),
                            0.93f to palette.core,
                            0.98f to Color.White,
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
            .border(0.75.dp, Color(0x28FFFFFF), outerShape)
            .padding(canalWidth)
    ) {
        Box(
            modifier = Modifier
                .clip(innerShape)
                .background(innerBackground)
                .border(0.6.dp, Color(0x1EFFFFFF), innerShape)
        ) {
            content()
        }
    }
}

/**
 * Futuristic section heading bar wrapped in ONE smooth rotating neon laser beam
 * (replaces distracting per-card rotating lights so headings pop cleanly!).
 */
@Composable
fun SciFiSectionHeader(
    title: String,
    accentColor: Color = CineCyan,
    palette: NeonBeamPalette = NeonBeamPalette(tail = accentColor, core = accentColor),
    phaseOffset: Float = 0f,
    subtitle: String = "",
    modifier: Modifier = Modifier
) {
    NeonBeamBox(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        cornerRadius = 12.dp,
        canalWidth = 1.8.dp,
        palette = palette,
        dualBeam = false,
        phaseOffset = phaseOffset,
        innerBackground = Color(0xF00B1120)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier.weight(1f)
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
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.35.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = accentColor.copy(alpha = 0.9f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )
            }
        }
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
