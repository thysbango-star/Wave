package app.wave.android.ui.intro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import app.wave.android.ui.theme.Wave
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// Timeline (ms)
private const val T_END = 3900f
private const val T_WAVE_END = 1900f
private const val T_COLLAPSE_START = 1850f
private const val T_COLLAPSE_END = 2500f
private const val T_CONTROLS_IN = 2350f
private const val T_SCRUB_START = 2550f
private const val T_SCRUB_END = 3200f
private const val T_ZOOM_START = 3200f

// The logo's pill proportions (W, A, V, E) relative to pill width.
private val PILL_HEIGHTS = floatArrayOf(1.73f, 1f, 2.81f, 3.62f)
private val LETTERS = listOf("W", "A", "V", "E")
private const val GAP = 0.1f
private const val DOT_R = 0.25f
private const val SCRUB_TO = 0.62f

private fun clamp01(x: Float) = x.coerceIn(0f, 1f)
private fun window(t: Float, a: Float, b: Float) = clamp01((t - a) / (b - a))
private fun smooth(x: Float) = x * x * (3 - 2 * x)
private fun easeInOut(x: Float) = if (x < 0.5f) 4 * x * x * x else 1 - (-2 * x + 2).pow(3) / 2
private fun easeOut(x: Float) = 1 - (1 - x).pow(3)
private fun easeIn(x: Float) = x.pow(2.4f)
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * Wave's launch intro:
 *  1. the logo pills (W·A·V·E) bounce like an equaliser,
 *  2. they shrink and slide together into one line, the dot rolls to the start,
 *  3. the line becomes a playback slider — controls appear and the thumb scrubs,
 *  4. the camera zooms into the thumb and the app is revealed underneath.
 * Tap anywhere to skip.
 */
@Composable
fun IntroAnimation(onReveal: () -> Unit, onFinished: () -> Unit) {
    val time = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var done by remember { mutableStateOf(false) }
    val finish = {
        if (!done) {
            done = true
            onFinished()
        }
    }

    LaunchedEffect(Unit) {
        try {
            time.animateTo(T_END, tween(T_END.toInt(), easing = LinearEasing))
            finish()
        } catch (e: Exception) {
            // interrupted by "skip" — the skip coroutine finishes the job
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { time.value >= T_ZOOM_START }.first { it }
        onReveal()
    }

    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (time.value < T_ZOOM_START) scope.launch {
                    time.snapTo(T_ZOOM_START)
                    time.animateTo(T_END, tween((T_END - T_ZOOM_START).toInt(), easing = LinearEasing))
                    finish()
                }
            },
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val u = min(wPx * 0.155f, hPx * 0.085f)
        val g = u * GAP
        val logoW = 4 * u + 4 * g + 2 * DOT_R * u
        val x0 = (wPx - logoW) / 2f
        val cy = hPx * 0.45f
        val trackL = x0
        val trackR = x0 + 4 * u + 3 * g
        val trackW = trackR - trackL
        val lineH = u * 0.085f
        val thumbR = u * 0.17f

        val t = time.value
        val collapse = easeInOut(window(t, T_COLLAPSE_START, T_COLLAPSE_END))
        val scrub = easeOut(window(t, T_SCRUB_START, T_SCRUB_END)) * SCRUB_TO
        val zoom = easeIn(window(t, T_ZOOM_START, T_END))
        val appear = easeOut(window(t, 0f, 380f))
        val controls = smooth(window(t, T_CONTROLS_IN, T_CONTROLS_IN + 380f)) * (1f - smooth(window(t, T_ZOOM_START, T_ZOOM_START + 250f)))
        val thumbX = mix(x0 + 4 * (u + g) + DOT_R * u, trackL, collapse) + scrub * trackW

        val letterStyle = with(density) {
            TextStyle(color = Wave.Ink, fontWeight = FontWeight.Black, fontSize = (u * 0.46f).toSp())
        }
        val letterLayouts = remember(u) { LETTERS.map { measurer.measure(it, letterStyle) } }
        val tagStyle = with(density) {
            TextStyle(color = Wave.Muted, fontWeight = FontWeight.SemiBold, fontSize = (u * 0.2f).toSp(), letterSpacing = (u * 0.04f).toSp())
        }
        val tagLayout = remember(u) { measurer.measure("MUSIC APP · SINCE 2026", tagStyle) }
        val titleStyle = with(density) {
            TextStyle(color = Wave.White, fontWeight = FontWeight.ExtraBold, fontSize = (u * 0.34f).toSp())
        }
        val subStyle = with(density) { TextStyle(color = Wave.Muted, fontWeight = FontWeight.Medium, fontSize = (u * 0.22f).toSp()) }
        val titleLayout = remember(u) { measurer.measure("Welcome to Wave", titleStyle) }
        val subLayout = remember(u) { measurer.measure("Independent music, beautifully played", subStyle) }
        val timeStyle = with(density) { TextStyle(color = Wave.Muted, fontWeight = FontWeight.Medium, fontSize = (u * 0.18f).toSp()) }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 1f + 22f * zoom
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(thumbX / wPx, cy / hPx)
                    alpha = 1f - smooth(window(zoom, 0.25f, 1f))
                }
                .background(Wave.background),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                // ambient glow
                val pulse = 0.5f + 0.5f * sin(t / 600f * PI.toFloat())
                drawCircle(
                    Brush.radialGradient(
                        listOf(Wave.Electric.copy(alpha = 0.10f + 0.05f * pulse * (1 - collapse)), Color.Transparent),
                        center = Offset(wPx / 2, cy), radius = logoW * 0.9f,
                    ),
                    radius = logoW * 0.9f, center = Offset(wPx / 2, cy),
                )

                // wave amplitude envelope
                val amp = smooth(window(t, 150f, 500f)) * (1f - smooth(window(t, 1400f, T_WAVE_END)))
                val segW = trackW / 4f
                val pillColor = lerp(Wave.White, Wave.White.copy(alpha = 0.22f), collapse)

                for (i in 0 until 4) {
                    val baseH = PILL_HEIGHTS[i] * u
                    val wave = 1f + amp * 0.34f * sin((t / 620f) * 2f * PI.toFloat() - i * 0.95f)
                    val hWave = baseH * wave * mix(0.85f, 1f, appear)
                    val px = mix(x0 + i * (u + g), trackL + i * segW - if (i > 0) 0.5f else 0f, collapse)
                    val pw = mix(u, segW + if (i in 1..2) 1f else 0.5f, collapse)
                    val ph = mix(hWave, lineH, collapse)
                    val r = min(pw, ph) / 2f
                    drawRoundRect(
                        pillColor,
                        topLeft = Offset(px, cy - ph / 2f),
                        size = Size(pw, ph),
                        cornerRadius = CornerRadius(r, r),
                        alpha = appear,
                    )
                    // letters fade out as the pills start to shrink
                    val la = appear * (1f - smooth(window(t, T_COLLAPSE_START - 50f, T_COLLAPSE_START + 200f)))
                    if (la > 0.01f) {
                        val L = letterLayouts[i]
                        drawText(
                            L,
                            topLeft = Offset(px + pw / 2f - L.size.width / 2f, cy - L.size.height / 2f),
                            alpha = la,
                        )
                    }
                }

                // played portion of the slider
                if (collapse > 0.98f && scrub > 0f) {
                    drawRoundRect(
                        Wave.Electric,
                        topLeft = Offset(trackL, cy - lineH / 2f),
                        size = Size(thumbX - trackL, lineH),
                        cornerRadius = CornerRadius(lineH / 2f, lineH / 2f),
                    )
                }

                // the dot → slider thumb
                val dotR = mix(DOT_R * u, thumbR, collapse)
                drawCircle(Wave.Electric.copy(alpha = 0.22f * collapse), radius = dotR * 2.4f, center = Offset(thumbX, cy))
                drawCircle(Wave.Electric, radius = dotR, center = Offset(thumbX, cy), alpha = appear)

                // tagline under the logo
                val tagA = appear * (1f - smooth(window(t, T_COLLAPSE_START - 200f, T_COLLAPSE_START + 100f)))
                if (tagA > 0.01f) {
                    drawText(tagLayout, topLeft = Offset(x0, cy + PILL_HEIGHTS[3] * u / 2f + u * 0.35f), alpha = tagA)
                }

                // "now playing" text + timestamps once it's a player
                if (controls > 0.01f) {
                    val rise = (1 - controls) * u * 0.3f
                    drawText(titleLayout, topLeft = Offset(trackL, cy - u * 1.25f + rise), alpha = controls)
                    drawText(subLayout, topLeft = Offset(trackL, cy - u * 0.75f + rise), alpha = controls)
                    val elapsed = (scrub / SCRUB_TO * 0.62f * 204).roundToInt()
                    val e = measurer.measure("%d:%02d".format(elapsed / 60, elapsed % 60), timeStyle)
                    val total = measurer.measure("-%d:%02d".format((204 - elapsed) / 60, (204 - elapsed) % 60), timeStyle)
                    drawText(e, topLeft = Offset(trackL, cy + u * 0.3f), alpha = controls)
                    drawText(total, topLeft = Offset(trackR - total.size.width, cy + u * 0.3f), alpha = controls)
                }
            }

            // transport controls
            if (controls > 0.01f) {
                val iconSize = with(density) { (u * 0.42f).toDp() }
                val playSize = with(density) { (u * 0.95f).toDp() }
                val rowW = with(density) { trackW.toDp() }
                Row(
                    Modifier
                        .offset { IntOffset(trackL.roundToInt(), (cy + u * 0.95f + (1 - controls) * u * 0.3f).roundToInt()) }
                        .width(rowW)
                        .graphicsLayer { alpha = controls },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Shuffle, null, tint = Wave.Muted, modifier = Modifier.size(iconSize))
                    Icon(Icons.Rounded.SkipPrevious, null, tint = Wave.White, modifier = Modifier.size(iconSize * 1.3f))
                    Box(
                        Modifier.size(playSize).clip(CircleShape).background(Wave.GlassStrong),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Pause, null, tint = Wave.White, modifier = Modifier.size(iconSize * 1.2f))
                    }
                    Icon(Icons.Rounded.SkipNext, null, tint = Wave.White, modifier = Modifier.size(iconSize * 1.3f))
                    Icon(Icons.Rounded.Repeat, null, tint = Wave.Muted, modifier = Modifier.size(iconSize))
                }
            }
        }
    }
}
