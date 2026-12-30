package app.wave.android.ui.theme

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Wave palette: white surfaces, near-black type, one electric blue accent.
 * Token names are kept from the first theme so every screen follows the switch:
 * `White` is now the main text colour (ink), `Ink` is text on blue, `Forest*` are light surfaces.
 * Surfaces are flat: one fill, one hairline border, no stacked gloss.
 */
object Wave {
    val Black = Color(0xFFFFFFFF)          // page edge / scrim end (now white)
    val Forest950 = Color(0xFFFFFFFF)      // page background
    val Forest900 = Color(0xFFFFFFFF)      // sheets, dialogs
    val Forest800 = Color(0xFFF4F6FB)      // soft section fill
    val Forest700 = Color(0xFFE9EEF8)      // card fill
    val Forest500 = Color(0xFFB9C6E4)      // quiet blue-grey
    val Electric = Color(0xFF1F4BFF)       // electric blue accent
    val ElectricDeep = Color(0xFF1236D6)
    val White = Color(0xFF0B0D14)          // main text (ink)
    val Muted = Color(0xFF5A6275)
    val Faint = Color(0xFF9AA1B2)
    val Ink = Color(0xFFFFFFFF)            // text on blue / on ink
    val OnArt = Color(0xFFFFFFFF)          // text over photos
    val Danger = Color(0xFFE5484D)
    val Warning = Color(0xFFB7791F)

    val Glass = Color(0xFFF3F5FA)          // flat chip / control fill
    val GlassStrong = Color(0xFFE7EBF4)
    val GlassBorder = Color(0xFFE2E6EF)

    val background = Brush.verticalGradient(listOf(Color.White, Color.White))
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

private val WaveColors = lightColorScheme(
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
