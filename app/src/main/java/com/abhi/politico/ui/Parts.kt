package com.abhi.politico.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.abhi.politico.data.Term
import com.abhi.politico.data.findTerms
import com.abhi.politico.data.safeUrl

/** Opens a page in the browser; says so if the phone cannot. */
fun openPage(ctx: Context, url: String?) {
    val safe = safeUrl(url)
    try {
        if (safe == null) throw ActivityNotFoundException()
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safe)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(ctx, if (safe == null) "This source has no working web address." else "No browser is installed to open this page.", Toast.LENGTH_LONG).show()
    }
}

enum class Mark { Search, Bookmark, BookmarkOn, Settings, Back, Close }

/** The few icons the app needs, drawn in one line weight. */
@Composable
fun MarkButton(mark: Mark, label: String, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalPalette.current.text
    Box(modifier.size(48.dp).clip(Block).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }.testTag(tag), Alignment.Center) {
        Box(Modifier.size(24.dp).drawBehind { mark(mark, c) })
    }
}
private fun DrawScope.mark(m: Mark, c: Color) {
    val u = size.width / 24f; val st = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), 2f * u, StrokeCap.Round)
    when (m) {
        Mark.Search -> { drawCircle(c, 6.5f * u, Offset(10.5f * u, 10.5f * u), style = st); line(15.5f, 15.5f, 21f, 21f) }
        Mark.Bookmark, Mark.BookmarkOn -> {
            val p = Path().apply { moveTo(6 * u, 4 * u); lineTo(18 * u, 4 * u); lineTo(18 * u, 20 * u); lineTo(12 * u, 15.5f * u); lineTo(6 * u, 20 * u); close() }
            if (m == Mark.BookmarkOn) drawPath(p, c); drawPath(p, c, style = st)
        }
        Mark.Settings -> {
            line(3f, 7f, 21f, 7f); line(3f, 17f, 21f, 17f)
            drawCircle(c, 3f * u, Offset(9f * u, 7f * u)); drawCircle(c, 3f * u, Offset(15f * u, 17f * u))
        }
        Mark.Back -> { line(4f, 12f, 20f, 12f); line(4f, 12f, 10.5f, 5.5f); line(4f, 12f, 10.5f, 18.5f) }
        Mark.Close -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
    }
}

/** The same heading, in the same place, on every tab. */
@Composable
fun TabHeader(title: String, go: (String) -> Unit) {
    val marks: @Composable () -> Unit = {
        MarkButton(Mark.Search, "Search", "open_search") { go("search") }
        MarkButton(Mark.Bookmark, "Saved articles", "open_saved") { go("saved") }
        MarkButton(Mark.Settings, "Settings", "open_settings") { go("settings") }
    }
    // With big text the title needs the whole width.
    if (LocalDensity.current.fontScale > 1.2f) Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.align(Alignment.End).padding(end = 8.dp)) { marks() }
        Text(title, Modifier.padding(horizontal = Edge).semantics { heading() }, style = Type.head)
    } else Row(Modifier.fillMaxWidth().padding(start = Edge, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.head)
        marks()
    }
}

/** Top row of a page opened from a tab. The icon's own edge lines up with the text below. */
@Composable
fun PageBar(back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp), Arrangement.SpaceBetween,
) { MarkButton(Mark.Back, "Back", "back", onClick = back); Row(content = actions) }

@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) = Text(text, modifier.padding(horizontal = Edge).semantics { heading() }, style = Type.head)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(start = Edge, end = Edge, top = 36.dp, bottom = 8.dp).semantics { heading() }, style = Type.title)

/** Words to choose between; the chosen one is heavier and underlined. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(options: List<Pair<T, String>>, chosen: T, tag: String, modifier: Modifier = Modifier, pick: (T) -> Unit) = FlowRow(
    modifier.padding(horizontal = Edge - 6.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    val p = LocalPalette.current
    for ((value, label) in options) {
        val on = value == chosen
        Box(
            Modifier.heightIn(min = 48.dp).clip(Block).selectable(on, role = Role.Tab) { pick(value) }.padding(horizontal = 6.dp).testTag("${tag}_$label"),
            Alignment.CenterStart,
        ) { Text(label, style = Type.small, color = if (on) p.text else p.small, fontWeight = if (on) Type.heavy else FontWeight.Normal, textDecoration = if (on) TextDecoration.Underline else null) }
    }
}

/** The one main action of a page. */
@Composable
fun MainButton(label: String, tag: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(Block).background(if (enabled) p.button else p.bar)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp).testTag(tag), Alignment.Center,
    ) { Text(label, style = Type.body, fontWeight = Type.heavy, color = if (enabled) p.onButton else p.small) }
}

@Composable
fun TextLink(label: String, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = Edge, vertical = 8.dp).testTag(tag), Alignment.CenterStart,
) { Text(label, style = Type.body, textDecoration = TextDecoration.Underline) }

/** A row of any list: title, an optional line, then where and when. The whole row opens it. */
@Composable
fun Item(title: String, line: String?, under: AnnotatedString?, tag: String, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = Edge, vertical = 13.dp).testTag(tag), Arrangement.spacedBy(4.dp),
) {
    Text(title, style = Type.title)
    if (!line.isNullOrBlank()) Text(line, style = Type.body)
    if (!under.isNullOrBlank()) Text(under, style = Type.small, color = LocalPalette.current.small)
}

/** What an empty screen says. */
@Composable
fun Nothing(text: String) = Text(text, Modifier.padding(horizontal = Edge, vertical = 16.dp).testTag("nothing"), style = Type.body)

/** "Mining. Alleged. Ministry of Mines, 17 Aug 2026": only what is not official gets a word, in wine. */
@Composable
fun metaText(meta: String, label: String?, wine: Color = LocalPalette.current.wine): AnnotatedString = buildAnnotatedString {
    if (label.isNullOrBlank()) append(meta) else {
        val cut = meta.indexOf(". ")
        append(if (cut < 0) "$meta. " else meta.substring(0, cut + 2))
        pushStyle(SpanStyle(color = wine, fontWeight = FontWeight.SemiBold)); append(label.replaceFirstChar { it.uppercase() }); pop()
        if (cut >= 0) { append(". "); append(meta.substring(cut + 2)) }
    }
}

/** Text whose dictionary words can be tapped. Tapping anywhere else shows the source, where there is one. */
@Composable
fun Reading(text: String, terms: List<Term>, onTerm: (Term) -> Unit, modifier: Modifier = Modifier, style: TextStyle = Type.body, tag: String = "", onSource: (() -> Unit)? = null) {
    val marked = remember(text, terms, onTerm) {
        buildAnnotatedString {
            append(text)
            for ((s, e, t) in findTerms(text, terms)) addLink(LinkAnnotation.Clickable("term", TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))) { onTerm(t) }, s, e)
        }
    }
    val tap = if (onSource == null) Modifier else Modifier.clickable(onClickLabel = "Show the source", onClick = onSource)
    Text(marked, modifier.fillMaxWidth().then(tap).padding(horizontal = Edge, vertical = 6.dp).testTag(tag), style = style)
}

/** Down for lose, up for gain, a bar for no change, a ring for unclear, so colour is never the only sign. */
@Composable
fun EffectShape(effect: String, color: Color) = Box(Modifier.size(16.dp).drawBehind {
    val u = size.width / 16f
    fun tri(vararg xy: Float) = drawPath(Path().apply { moveTo(xy[0] * u, xy[1] * u); lineTo(xy[2] * u, xy[3] * u); lineTo(xy[4] * u, xy[5] * u); close() }, color)
    when (effect) {
        "loses" -> tri(1f, 3f, 15f, 3f, 8f, 14f)
        "gains" -> tri(1f, 13f, 15f, 13f, 8f, 2f)
        "no change" -> drawRect(color, Offset(1 * u, 6 * u), Size(14 * u, 4 * u))
        else -> drawCircle(color, 6 * u, style = Stroke(2.5f * u))
    }
})

@Composable
fun Dot(color: Color, modifier: Modifier = Modifier) = Box(modifier.size(16.dp).drawBehind { drawCircle(color) })
