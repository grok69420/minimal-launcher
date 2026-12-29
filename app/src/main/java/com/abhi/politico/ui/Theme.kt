package com.abhi.politico.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.abhi.politico.R
import com.abhi.politico.data.Shade
import com.abhi.politico.data.TextSize

/** Values from the plan's "Day and night colours" and the four final screens. Teal: current stage and gains. Wine: losses and anything not settled. */
class Palette(
    val night: Boolean, val ground: Color, val text: Color, val small: Color, val teal: Color, val wine: Color,
    val bar: Color, val lead: Color, val onLead: Color, val leadSmall: Color, val leadTeal: Color, val leadWine: Color, val leadRule: Color, val rule: Color,
    val before: Color, val after: Color, val onAfter: Color, val gain: Color, val lose: Color, val onBlock: Color, val same: Color,
    val button: Color, val onButton: Color,
)
private val Day = Palette(
    night = false, ground = Color(0xFFE3E3DE), text = Color(0xFF262725), small = Color(0xFF50524E), teal = Color(0xFF0B6057), wine = Color(0xFF71282F),
    bar = Color(0xFFD5D5CF), lead = Color(0xFF30322F), onLead = Color(0xFFE8E8E3), leadSmall = Color(0xFFC0C2BC), leadTeal = Color(0xFF8CCFC8), leadWine = Color(0xFFDAA4AA), leadRule = Color(0xFF656863), rule = Color(0xFFAEB0A9),
    before = Color(0xFFF0F0EC), after = Color(0xFF30322F), onAfter = Color(0xFFE8E8E3), gain = Color(0xFF0B6057), lose = Color(0xFF71282F), onBlock = Color(0xFFF0F0EC), same = Color(0xFFD5D5CF),
    button = Color(0xFF262725), onButton = Color(0xFFE8E8E3),
)
private val Night = Palette(
    night = true, ground = Color(0xFF1B1A18), text = Color(0xFFD8D4CA), small = Color(0xFFABA69B), teal = Color(0xFF85BCB7), wine = Color(0xFFDAA4AA),
    bar = Color(0xFF262522), lead = Color(0xFF282623), onLead = Color(0xFFD8D4CA), leadSmall = Color(0xFFABA69B), leadTeal = Color(0xFF85BCB7), leadWine = Color(0xFFDAA4AA), leadRule = Color(0xFF5E5B54), rule = Color(0xFF57544D),
    before = Color(0xFF262522), after = Color(0xFF3A3732), onAfter = Color(0xFFDEDAD0), gain = Color(0xFF233E3B), lose = Color(0xFF492D2F), onBlock = Color(0xFFDEDAD0), same = Color(0xFF232220),
    button = Color(0xFFBDB8AC), onButton = Color(0xFF1B1A18),
)
val LocalPalette = staticCompositionLocalOf { Day }

val Anek = FontFamily(
    Font(R.font.anek_regular, FontWeight.Normal), Font(R.font.anek_semibold, FontWeight.SemiBold),
    Font(R.font.anek_bold, FontWeight.Bold), Font(R.font.anek_extrabold, FontWeight.ExtraBold),
)

/** Four sizes: 38 headline, 22 heading, 18 reading, 16 small. */
object Type {
    private val base = TextStyle(fontFamily = Anek, platformStyle = PlatformTextStyle(includeFontPadding = false))
    /** Bold type glows on a dark screen, so night uses one weight less. */
    val heavy: FontWeight @Composable get() = if (LocalPalette.current.night) FontWeight.Bold else FontWeight.ExtraBold
    val head: TextStyle @Composable get() = base.copy(fontSize = 38.sp, lineHeight = 41.sp, fontWeight = heavy, letterSpacing = (-0.02).em, lineBreak = LineBreak.Heading)
    val title: TextStyle @Composable get() = base.copy(fontSize = 22.sp, lineHeight = 27.5.sp, fontWeight = heavy, lineBreak = LineBreak.Heading)
    val body = base.copy(fontSize = 18.sp, lineHeight = 26.sp, lineBreak = LineBreak.Paragraph)
    val strong = body.copy(fontWeight = FontWeight.SemiBold)
    val small = base.copy(fontSize = 16.sp, lineHeight = 23.sp)
}
val Block = RoundedCornerShape(6.dp)
val Edge = 20.dp

@Composable
fun PoliticoTheme(shade: Shade, size: TextSize, content: @Composable () -> Unit) {
    val night = when (shade) { Shade.Phone -> isSystemInDarkTheme(); Shade.Day -> false; Shade.Night -> true }
    val p = if (night) Night else Day
    val scheme = (if (night) darkColorScheme() else lightColorScheme()).copy(
        primary = p.text, onPrimary = p.ground, background = p.ground, onBackground = p.text, surface = p.ground, onSurface = p.text,
        surfaceContainerLow = p.ground, surfaceContainer = p.bar, onSurfaceVariant = p.small, outline = p.small, error = p.wine,
    )
    val d = LocalDensity.current
    CompositionLocalProvider(LocalPalette provides p, LocalDensity provides Density(d.density, d.fontScale * size.scale)) {
        MaterialTheme(colorScheme = scheme) { CompositionLocalProvider(LocalTextStyle provides Type.body, LocalContentColor provides p.text, content = content) }
    }
}
