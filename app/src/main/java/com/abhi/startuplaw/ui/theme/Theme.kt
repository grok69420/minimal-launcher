package com.abhi.startuplaw.ui.theme

import com.abhi.startuplaw.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.Font
import androidx.compose.foundation.shape.RoundedCornerShape
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography

/** Igloo-inspired palette: night ice, frosted glass, a cold cyan glow. */
object Ice {
    val Night = Color(0xFF05080D)
    val Deep = Color(0xFF0A111B)
    val Glass = Color(0x14CFE9FF)
    val GlassHi = Color(0x24CFE9FF)
    val Edge = Color(0x33CFE9FF)
    val EdgeLo = Color(0x0FCFE9FF)
    val Frost = Color(0xFFEAF4FA)
    val Mist = Color(0xFF9AAEBD)
    /** Quietest text. At least 4.5:1 even on a frosted card (WCAG AA). */
    val Dim = Color(0xFF8398A9)
    val Cyan = Color(0xFF8FE8FF)
    val CyanDeep = Color(0xFF2BB8E0)
    val Mint = Color(0xFF7CF5C8)
    val Amber = Color(0xFFFFC46B)
    val Coral = Color(0xFFFF8A9A)
    /** Fill of the lead card. */
    val LeadHi = Color(0xFF103D52)
    val Lead = Color(0xFF0B2636)
    val OnCyan = Color(0xFF03121A)

    // Colour says something, always the same thing: Cyan is the main action, the open item or how far you
    // are; Mint is done, right or still good; Amber is new or undecided; Coral is wrong, risky or gone.
    // Everything else is Frost, Mist or Dim.

    /** Cyan while something is under way, Mint once all of it is done. */
    fun progress(done: Int, total: Int) = if (total > 0 && done >= total) Mint else Cyan
}

/** One typeface for the whole app, bundled so it looks the same on every phone and works offline. Licence: assets/SchibstedGrotesk-OFL.txt. */
val Grotesk = FontFamily(Font(R.font.schibsted_regular, FontWeight.Normal), Font(R.font.schibsted_semibold, FontWeight.SemiBold))

private fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tight: Float = 0f, numbers: String? = null) =
    TextStyle(fontFamily = Grotesk, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tight.sp, fontFeatureSettings = numbers)

// Five sizes only: 28 lead, 22 heading, 17 title and reading, 15 text and buttons, 12 label. Label digits share one width.
private val typography = Typography(
    headlineMedium = type(28, 33, FontWeight.SemiBold, -0.4f),
    headlineSmall = type(22, 28, FontWeight.SemiBold, -0.2f),
    titleLarge = type(17, 23, FontWeight.SemiBold),
    titleMedium = type(17, 23, FontWeight.SemiBold),
    bodyLarge = type(17, 26),
    bodyMedium = type(15, 23),
    labelLarge = type(15, 20, FontWeight.SemiBold, numbers = "tnum"),
    labelMedium = type(12, 17, numbers = "tnum"),
    labelSmall = type(12, 17, numbers = "tnum"),
)

/** Three corner sizes, plus the full pill. */
object Corner {
    val Small = RoundedCornerShape(12.dp)
    val Medium = RoundedCornerShape(16.dp)
    val Large = RoundedCornerShape(20.dp)
}

private val scheme = darkColorScheme(
    primary = Ice.Cyan, onPrimary = Ice.OnCyan,
    secondary = Ice.CyanDeep, onSecondary = Ice.Night,
    tertiary = Ice.Mint,
    background = Ice.Night, onBackground = Ice.Frost,
    surface = Ice.Deep, onSurface = Ice.Frost,
    surfaceVariant = Color(0xFF111B27), onSurfaceVariant = Ice.Mist,
    surfaceContainer = Color(0xFF0D1620), surfaceContainerHigh = Color(0xFF121D2A),
    outline = Ice.Edge, outlineVariant = Ice.EdgeLo,
    error = Ice.Coral,
)

/** True when the phone's animator scale is 0 (Remove animations): we then skip decorative motion. */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun IceTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val reduced = remember {
        runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    CompositionLocalProvider(LocalReducedMotion provides reduced) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
