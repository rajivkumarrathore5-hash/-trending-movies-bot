package `in`.cinepulse.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.cinepulse.app.ui.theme.*
import kotlin.math.PI
import kotlin.math.sin

/**
 * Shared single GPU animation clock (0f..360f smooth phase cycle at 2.8s linear infinite).
 * Converted to a gentle sine breathing wave strictly inside the draw phase so scrolling
 * stays silky 60/120fps with zero recompositions!
 */
val LocalNeonBeamAngle = staticCompositionLocalOf<State<Float>> {
    mutableFloatStateOf(0f)
}

@Composable
fun ProvideNeonBeamClock(content: @Composable () -> Unit) {
    val transition = rememberInfiniteTransition(label = "scifi_neon_breath_clock")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scifi_neon_breath_phase"
    )
    CompositionLocalProvider(LocalNeonBeamAngle provides phase) {
        content()
    }
}

/**
 * Predefined Sci-Fi neon glow palettes.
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
        core = Color(0xFF00E5FF)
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
 * Pure Edge-Only Breathing Neon Glow Box!
 *
 * ZERO center fill / ZERO spinning diagonal wedge:
 * - Draws ONLY `Stroke` rounded-rect borders around the outer edge perimeter.
 * - Smoothly breathes/pulses intensity (dim <-> bright neon edge glow) using a sine wave
 *   from the shared GPU animation clock with optional `phaseOffset` wave staggering.
 * - Guaranteed 100% clean dark interior — mathematically impossible for light to bleed into the middle!
 */
@Composable
fun NeonBeamBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    canalWidth: Dp = 2.dp,
    palette: NeonBeamPalette = NeonPalettes.CyberCyan,
    @Suppress("UNUSED_PARAMETER") dualBeam: Boolean = false,
    phaseOffset: Float = 0f,
    innerBackground: Color = CineSurface,
    @Suppress("UNUSED_PARAMETER") trackBaseColor: Color = Color(0xFF131C30),
    content: @Composable BoxScope.() -> Unit
) {
    val phaseState = LocalNeonBeamAngle.current
    val shape = RoundedCornerShape(cornerRadius)
    val solidBg = innerBackground.copy(alpha = 1f)

    Box(
        propagateMinConstraints = true,
        modifier = modifier
            .drawWithContent {
                val rad = ((phaseState.value + phaseOffset) % 360f) * (PI / 180.0)
                // Smooth breathing factor in [0f..1f] (light kam-zyada hoti hai)
                val breath = ((sin(rad) + 1.0) * 0.5).toFloat()

                val baseStroke = canalWidth.toPx().coerceAtLeast(1.5.dp.toPx())
                val crPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)

                // Draw outer soft ambient neon halo strictly OUTSIDE the box edge (no center fill!)
                val outerPad = baseStroke * 2.1f
                drawRoundRect(
                    color = palette.tail.copy(alpha = 0.06f + 0.14f * breath),
                    topLeft = Offset(-outerPad, -outerPad),
                    size = Size(size.width + outerPad * 2f, size.height + outerPad * 2f),
                    cornerRadius = CornerRadius(crPx + outerPad, crPx + outerPad),
                    style = Stroke(width = baseStroke * 3.2f)
                )

                // Draw mid neon bloom strictly along the edge
                val midPad = baseStroke * 0.9f
                drawRoundRect(
                    color = palette.core.copy(alpha = 0.12f + 0.24f * breath),
                    topLeft = Offset(-midPad, -midPad),
                    size = Size(size.width + midPad * 2f, size.height + midPad * 2f),
                    cornerRadius = CornerRadius(crPx + midPad, crPx + midPad),
                    style = Stroke(width = baseStroke * 1.6f)
                )

                // Render the box background + user content cleanly (ZERO light in the middle!)
                drawContent()

                // Crisp breathing neon border stroke right on the perimeter
                val inset = baseStroke * 0.5f
                drawRoundRect(
                    color = palette.core.copy(alpha = 0.28f + 0.67f * breath),
                    topLeft = Offset(inset, inset),
                    size = Size((size.width - baseStroke).coerceAtLeast(1f), (size.height - baseStroke).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius((crPx - inset).coerceAtLeast(1f), (crPx - inset).coerceAtLeast(1f)),
                    style = Stroke(width = baseStroke)
                )

                // Subtle white-hot inner edge sheen at peak glow only
                if (breath > 0.35f) {
                    val sheenAlpha = ((breath - 0.35f) / 0.65f) * 0.38f
                    val thin = 0.9.dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = sheenAlpha),
                        topLeft = Offset(inset, inset),
                        size = Size((size.width - baseStroke).coerceAtLeast(1f), (size.height - baseStroke).coerceAtLeast(1f)),
                        cornerRadius = CornerRadius((crPx - inset).coerceAtLeast(1f), (crPx - inset).coerceAtLeast(1f)),
                        style = Stroke(width = thin)
                    )
                }
            }
            .clip(shape)
            .background(solidBg)
    ) {
        content()
    }
}

/**
 * Futuristic section heading bar with a soft, clean edge-only breathing neon glow.
 * Zero light in the middle — crisp readable typography!
 */
@Composable
fun SciFiSectionHeader(
    title: String,
    accentColor: Color = CineCyan,
    palette: NeonBeamPalette = NeonBeamPalette(tail = accentColor, core = accentColor),
    phaseOffset: Float = 0f,
    subtitle: String = "",
    canScrollPrev: Boolean = false,
    canScrollNext: Boolean = false,
    onPrev: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    NeonBeamBox(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        cornerRadius = 12.dp,
        canalWidth = 1.6.dp,
        palette = palette,
        dualBeam = false,
        phaseOffset = phaseOffset,
        innerBackground = Color(0xFF0B1120)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 8.dp),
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = accentColor.copy(alpha = 0.92f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(end = if (onPrev != null || onNext != null) 4.dp else 0.dp)
                    )
                }
                if (onPrev != null) {
                    HeaderNavButton(
                        icon = Icons.Filled.ChevronLeft,
                        contentDescription = "Previous $title",
                        enabled = canScrollPrev,
                        accentColor = accentColor,
                        onClick = onPrev
                    )
                }
                if (onNext != null) {
                    HeaderNavButton(
                        icon = Icons.Filled.ChevronRight,
                        contentDescription = "Next $title",
                        enabled = canScrollNext,
                        accentColor = accentColor,
                        onClick = onNext
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderNavButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) accentColor.copy(alpha = 0.16f) else Color(0xFF0E1626))
            .border(
                width = 1.dp,
                color = if (enabled) accentColor.copy(alpha = 0.72f) else Color(0x2864748B),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) Color.White else Color(0x5594A3B8),
            modifier = Modifier.size(18.dp)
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
