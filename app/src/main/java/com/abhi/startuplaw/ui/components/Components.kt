package com.abhi.startuplaw.ui.components

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.abhi.startuplaw.ui.theme.Corner
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abhi.startuplaw.data.Link
import com.abhi.startuplaw.data.StatusKind
import com.abhi.startuplaw.ui.theme.Ice
import com.abhi.startuplaw.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay

val CardShape = Corner.Large
val PillShape = RoundedCornerShape(50)

/** Frosted-glass panel with a faint top-lit edge. */
@Composable
fun FrostCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    accent: Color? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    /** For cards that open in place: tells screen readers whether the card is open. */
    expanded: Boolean? = null,
    /** The one card a page is about: filled with deep ice so it stands out from the rest. */
    lead: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val top by animateColorAsState(accent?.copy(alpha = 0.55f) ?: Ice.Edge, androidx.compose.animation.core.tween(Motion.MEDIUM), label = "edge")
    val edge = Brush.verticalGradient(listOf(top, Ice.EdgeLo))
    val source = remember { MutableInteractionSource() }
    Column(
        modifier
            .pressScale(source, enabled = onClick != null, to = 0.975f)
            .clip(CardShape)
            .background(if (lead) Brush.linearGradient(listOf(Ice.LeadHi, Ice.Lead)) else Brush.verticalGradient(listOf(Ice.GlassHi, Ice.Glass)))
            .border(BorderStroke(1.dp, edge), CardShape)
            .then(if (onClick != null) Modifier.clickable(interactionSource = source, indication = LocalIndication.current, role = Role.Button, onClick = onClick) else Modifier)
            .then(if (expanded != null) Modifier.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" } else Modifier)
            .padding(padding),
        content = content,
    )
}

/** True when the phone's text size is well above normal: side-by-side text then stacks so words are not cut. */
@Composable
fun bigText(): Boolean = LocalDensity.current.fontScale > 1.15f

/** A label with something at its right edge; the two stack when the phone's text is large. */
@Composable
fun SplitRow(lead: @Composable (Modifier) -> Unit, trail: @Composable () -> Unit) {
    if (bigText()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { lead(Modifier); trail() }
    else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { lead(Modifier.weight(1f)); trail() }
}

/** Small label for a value or a list. Written as typed, never in capitals. */
@Composable
fun Hud(text: String, modifier: Modifier = Modifier, color: Color = Ice.Cyan.copy(alpha = 0.85f), style: TextStyle = MaterialTheme.typography.labelMedium) {
    Text(text, modifier, color = color, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** Short facts side by side (court, year, citation). Space separates them, never a character; they wrap when long. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Meta(vararg parts: String, modifier: Modifier = Modifier, color: Color = Ice.Dim) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        parts.forEach { if (it.isNotBlank()) Hud(it, color = color, style = MaterialTheme.typography.labelSmall) }
    }
}

/** The name at the top of a detail page. */
@Composable
fun PageHeading(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = Ice.Frost)
}

@Composable
fun Pill(text: String, color: Color = Ice.Cyan, modifier: Modifier = Modifier, filled: Boolean = false) {
    Box(
        modifier
            .clip(PillShape)
            .background(if (filled) color else color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = if (filled) 1f else 0.45f), PillShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = if (filled) Ice.OnCyan else color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A case's status as a pill, only when the rule no longer stands as decided (narrowed, overruled, pending).
 * Good law is the normal state, so it gets no pill: a list then shows its exceptions at a glance.
 */
@Composable
fun StatusPill(kind: StatusKind, modifier: Modifier = Modifier) {
    if (kind != StatusKind.GOOD) Pill(kind.label, statusColor(kind.label), modifier)
}

/** Selectable filter chip (48dp touch target). */
@Composable
fun FilterPill(text: String, selected: Boolean, onClick: () -> Unit, color: Color = Ice.Cyan, count: Int? = null, lead: String? = null) {
    val source = remember { MutableInteractionSource() }
    val fill by animateColorAsState(if (selected) color else Color.Transparent, androidx.compose.animation.core.tween(Motion.SHORT), label = "pill")
    val line by animateColorAsState(if (selected) color else Ice.Edge, androidx.compose.animation.core.tween(Motion.SHORT), label = "pillEdge")
    val ink by animateColorAsState(if (selected) Ice.OnCyan else Ice.Frost, androidx.compose.animation.core.tween(Motion.SHORT), label = "pillInk")
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .pressScale(source, to = 0.94f)
            .heightIn(min = 40.dp)
            .clip(PillShape)
            .background(fill)
            .border(1.dp, line, PillShape)
            .clickable(interactionSource = source, indication = LocalIndication.current, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        // The number is set lighter than the name, with space between them.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val quiet = ink.copy(alpha = 0.75f)
            if (lead != null) Text(lead, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Normal, color = quiet, maxLines = 1)
            Text(text, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1)
            if (count != null) Text("$count", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Normal, color = quiet, maxLines = 1)
        }
    }
}

@Composable
fun IceButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true, color: Color = Ice.Cyan, icon: Glyph? = null) {
    val c by animateColorAsState(if (enabled) color else Ice.Dim, androidx.compose.animation.core.tween(Motion.MEDIUM), label = "btn")
    val fill by animateColorAsState(if (primary) c else Color.Transparent, androidx.compose.animation.core.tween(Motion.MEDIUM), label = "btnFill")
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressScale(source, enabled = enabled, to = 0.95f)
            .heightIn(min = 48.dp)
            .clip(PillShape)
            .background(fill)
            .border(1.dp, if (primary) c else c.copy(alpha = 0.6f), PillShape)
            .clickable(interactionSource = source, indication = LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (primary) Ice.OnCyan else c
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, ink, 18.dp)
            Text(text, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1)
        }
    }
}

/** Thin HUD corner brackets around content, like a targeting frame. */
fun Modifier.hudFrame(color: Color = Ice.Cyan.copy(alpha = 0.5f), len: Dp = 14.dp) = drawBehind {
    val l = len.toPx(); val s = 1.5.dp.toPx()
    fun corner(x: Float, y: Float, dx: Float, dy: Float) {
        drawLine(color, Offset(x, y), Offset(x + dx * l, y), s, StrokeCap.Square)
        drawLine(color, Offset(x, y), Offset(x, y + dy * l), s, StrokeCap.Square)
    }
    corner(0f, 0f, 1f, 1f); corner(size.width, 0f, -1f, 1f)
    corner(0f, size.height, 1f, -1f); corner(size.width, size.height, -1f, -1f)
}

@Composable
fun ProgressRing(fraction: Float, size: Dp, stroke: Dp = 6.dp, color: Color = Ice.Cyan, content: @Composable () -> Unit = {}) {
    val reduced = LocalReducedMotion.current
    val anim = remember { Animatable(if (reduced) fraction else 0f) }
    LaunchedEffect(fraction) { if (reduced) anim.snapTo(fraction) else anim.animateTo(fraction, tween(900, easing = Motion.Emphasized)) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = stroke.toPx()
            drawArc(Ice.Edge, -90f, 360f, false, style = Stroke(w), topLeft = Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w))
            drawArc(
                Brush.sweepGradient(listOf(Ice.CyanDeep, color, Ice.Frost, Ice.CyanDeep)), -90f, 360f * anim.value, false,
                style = Stroke(w, cap = StrokeCap.Round), topLeft = Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w),
            )
        }
        content()
    }
}

@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val target = fraction.coerceIn(0f, 1f)
    val anim = remember { Animatable(if (reduced) target else 0f) }
    LaunchedEffect(target) { if (reduced) anim.snapTo(target) else anim.animateTo(target, tween(700, easing = Motion.Emphasized)) }
    Box(modifier.fillMaxWidth().height(4.dp).clip(PillShape).background(Ice.Edge)) {
        Box(Modifier.fillMaxWidth(anim.value).height(4.dp).clip(PillShape).background(color))
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(top = 8.dp, bottom = 4.dp)) {
        Text(text, style = MaterialTheme.typography.titleLarge, color = Ice.Frost, modifier = Modifier.semantics { heading() })
    }
}

/** A labelled block of prose inside a detail screen. */
@Composable
fun Block(label: String, text: String, color: Color = Ice.Cyan, note: String = "") {
    if (text.isBlank()) return
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
            Hud(label, color = color)
            if (note.isNotBlank()) { Spacer(Modifier.width(14.dp)); Hud(note, color = Ice.Dim) }
        }
        Spacer(Modifier.height(6.dp))
        LawText(text, MaterialTheme.typography.bodyLarge, Ice.Frost.copy(alpha = 0.92f))
    }
}

@Composable
fun Bullet(text: String, color: Color = Ice.Cyan, modifier: Modifier = Modifier, tappable: Boolean = true) {
    Row(Modifier.padding(vertical = 4.dp)) {
        Box(Modifier.padding(top = 9.dp, end = 12.dp).size(6.dp).clip(CircleShape).background(color))
        if (tappable) LawText(text, MaterialTheme.typography.bodyMedium, Ice.Frost, modifier)
        else Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = Ice.Frost)
    }
}

@Composable
fun SourceLinks(links: List<Link>) {
    val ctx = LocalContext.current
    val safe = links.filter { it.isSafe }
    if (safe.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Hud("Sources", color = Ice.Dim)
        safe.forEach { l ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(Corner.Small).clickable(role = Role.Button) { openLink(ctx, l.u) }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(26.dp)) { Icon(Glyph.Open, Ice.Cyan, 16.dp) }
                Column(Modifier.weight(1f)) {
                    Text(l.t.ifBlank { Uri.parse(l.u).host ?: l.u }, style = MaterialTheme.typography.bodyMedium, color = Ice.Frost)
                    Text(Uri.parse(l.u).host.orEmpty(), style = MaterialTheme.typography.labelSmall, color = Ice.Dim, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun RowScope.Stat(value: String, label: String, color: Color = Ice.Frost) {
    Column(Modifier.weight(1f)) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = color)
        Hud(label, color = Ice.Dim, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun EmptyNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Ice.Mist, modifier = Modifier.padding(vertical = 24.dp))
}

fun statusColor(s: String): Color {
    val t = s.lowercase()
    return when {
        t.startsWith("good law") || "kept control" in t || "survived" in t || "won" in t || "in place" in t -> Ice.Mint
        "ongoing" in t || "pending" in t || "narrow" in t || "partly" in t || "rework" in t -> Ice.Amber
        "closed" in t || "abolished" in t || "overrul" in t || "supersed" in t || "ousted" in t || "lost" in t || "collapsed" in t || "bankrupt" in t -> Ice.Coral
        else -> Ice.Mist
    }
}

/** Opens an https link in a dark Custom Tab, falling back to any browser. Never crashes. */
fun openLink(ctx: Context, url: String) {
    if (!url.startsWith("https://")) return
    val uri = Uri.parse(url)
    runCatching {
        val params = CustomTabColorSchemeParams.Builder().setToolbarColor(Ice.Night.toArgb()).setNavigationBarColor(Ice.Night.toArgb()).build()
        CustomTabsIntent.Builder().setDefaultColorSchemeParams(params).setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK).setShowTitle(true)
            .build().launchUrl(ctx, uri)
    }.recoverCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { if (it !is ActivityNotFoundException) it.printStackTrace() }
}

/** Opens a link in whichever app handles it (e.g. the Claude app for claude.ai links). */
fun openExternal(ctx: Context, url: String) {
    if (!url.startsWith("https://")) return
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { openLink(ctx, url) }
}
