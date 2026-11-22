package app.wave.android.ui.theme

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Wave palette — black & white logo, forest greens, one electric accent. */
object Wave {
    val Black = Color(0xFF050806)
    val Forest950 = Color(0xFF07140D)
    val Forest900 = Color(0xFF0B2016)
    val Forest800 = Color(0xFF10301F)
    val Forest700 = Color(0xFF174A2E)
    val Forest500 = Color(0xFF2C7A4E)
    val Electric = Color(0xFF3DF27A)
    val ElectricDeep = Color(0xFF22C55E)
    val White = Color(0xFFF2F5F0)
    val Muted = Color(0xFFA9B8AE)
    val Faint = Color(0xFF6E8076)
    val Ink = Color(0xFF111412)
    val Danger = Color(0xFFFF6B6B)
    val Warning = Color(0xFFFFC857)

    val Glass = Color.White.copy(alpha = 0.07f)
    val GlassStrong = Color.White.copy(alpha = 0.12f)
    val GlassBorder = Color.White.copy(alpha = 0.10f)

    val background = Brush.verticalGradient(
        0f to Forest800,
        0.35f to Forest900,
        0.75f to Forest950,
        1f to Black,
    )
}

fun Modifier.waveBackground(): Modifier = this.background(Wave.background)

private val Sans = FontFamily.SansSerif

private val WaveTypography = Typography(
    displayLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Black, fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-1.2).sp),
    displayMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Black, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-1).sp),
    headlineLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.4.sp),
)

private val WaveColors = darkColorScheme(
    primary = Wave.Electric,
    onPrimary = Wave.Ink,
    primaryContainer = Wave.Forest700,
    onPrimaryContainer = Wave.White,
    secondary = Wave.White,
    onSecondary = Wave.Ink,
    background = Wave.Forest950,
    onBackground = Wave.White,
    surface = Wave.Forest900,
    onSurface = Wave.White,
    surfaceVariant = Wave.Forest800,
    onSurfaceVariant = Wave.Muted,
    surfaceContainer = Wave.Forest900,
    surfaceContainerHigh = Wave.Forest800,
    surfaceContainerHighest = Wave.Forest700,
    outline = Wave.GlassBorder,
    outlineVariant = Wave.GlassBorder,
    error = Wave.Danger,
)

@Composable
fun WaveTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = WaveColors, typography = WaveTypography, content = content)
}
