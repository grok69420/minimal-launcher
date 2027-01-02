package com.abhi.politico.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.abhi.politico.data.Affected
import com.abhi.politico.data.Article
import com.abhi.politico.data.Bill
import com.abhi.politico.data.Edition
import com.abhi.politico.data.Lesson
import com.abhi.politico.data.Said
import com.abhi.politico.data.SourceDoc
import com.abhi.politico.data.Term
import com.abhi.politico.data.meta
import com.abhi.politico.data.niceDate
import com.abhi.politico.data.steps

private val Foot = PaddingValues(bottom = 32.dp)

/** What the one bottom panel shows. Opening another replaces it, so panels never stack. */
sealed interface Panel {
    data class Word(val term: Term) : Panel
    data class Proof(val passages: List<Pair<String, SourceDoc?>>) : Panel
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PanelSheet(panel: Panel, ed: Edition?, close: () -> Unit, go: (String) -> Unit) {
    val p = LocalPalette.current; val ctx = LocalContext.current; val size = LocalDensity.current
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.bar, contentColor = p.text, dragHandle = null, shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp), tonalElevation = 0.dp) {
        // The panel is its own window, so the chosen text size has to be handed on.
        androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides size) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp).testTag("panel")) {
                Row(Modifier.fillMaxWidth().padding(start = Edge, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(when (panel) { is Panel.Word -> panel.term.term; is Panel.Proof -> "From the source" }, Modifier.weight(1f).semantics { heading() }, style = Type.title)
                    MarkButton(Mark.Close, "Close", "close_panel", onClick = close)
                }
                when (panel) {
                    is Panel.Word -> {
                        Text(panel.term.means, Modifier.padding(horizontal = Edge, vertical = 4.dp))
                        if (!panel.term.example.isNullOrBlank()) Text("Example: ${panel.term.example}", Modifier.padding(horizontal = Edge, vertical = 4.dp))
                        ed?.lesson(panel.term.lesson)?.let { l -> TextLink("Learn: ${l.title}", "panel_lesson") { close(); go("lesson/${l.id}") } }
                        for (s in panel.term.sources) TextLink("Open ${s.name}", "panel_source") { openPage(ctx, s.url) }
                    }
                    is Panel.Proof -> for ((text, s) in panel.passages) {
                        Text(text, Modifier.padding(horizontal = Edge, vertical = 4.dp))
                        if (s != null) TextLink("Open ${s.name}" + (niceDate(s.date)?.let { ", $it" } ?: ""), "panel_source") { openPage(ctx, s.url) }
                    }
                }
            }
        }
    }
}

@Composable
fun MissingPage(back: () -> Unit) = Column(Modifier.fillMaxSize()) {
    PageBar(back); Nothing("This page is no longer in the news file, which keeps 60 days.")
}

@Composable
fun ArticlePage(a: Article, ed: Edition?, saved: Boolean, back: () -> Unit, toggle: () -> Unit, go: (String) -> Unit, show: (Panel) -> Unit) {
    val p = LocalPalette.current; val ctx = LocalContext.current
    val terms = ed?.dictionary.orEmpty(); val bill = ed?.bill(a.bill)
    val word: (Term) -> Unit = remember(show) { { t -> show(Panel.Word(t)) } }
    fun proof(nums: List<Int>): (() -> Unit)? {
        val found = nums.mapNotNull { a.passages[it.toString()] }.map { it.t to a.sources.getOrNull(it.s) }
        return if (found.isEmpty()) null else ({ show(Panel.Proof(found)) })
    }
    LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = Foot) {
        item { PageBar(back) { MarkButton(if (saved) Mark.BookmarkOn else Mark.Bookmark, if (saved) "Remove from saved" else "Save this article", "save", onClick = toggle) } }
        item { PageTitle(a.headline.t) }
        item { Text(metaText(meta(a), a.label), Modifier.padding(start = Edge, end = Edge, top = 12.dp, bottom = 10.dp), style = Type.small, color = p.small) }
        if (bill != null && bill.steps().isNotEmpty()) item { Timeline(bill.steps(), p.text, p.small, p.teal, p.rule, Modifier.padding(horizontal = Edge, vertical = 6.dp)) }
        ed?.newer(a)?.let { n -> item { TextLink("Newer article: ${n.headline.t}", "later") { go("article/${n.id}") } } }
        ed?.note(a)?.let { n -> item { Reading(n, terms, word, style = Type.strong, tag = "note") } }
        item { Reading(a.summary.t, terms, word, tag = "summary", onSource = proof(a.summary.p)) }
        if (a.passages.isNotEmpty()) item { Text("Tap a sentence to see the source it comes from.", Modifier.padding(horizontal = Edge, vertical = 4.dp), style = Type.small, color = p.small) }

        lines("What happened", a.happened.map { it.t to it.p }, "happened", terms, word, ::proof)
        said("In their own words", a.quotes, true, terms, word, ::proof)
        lines("Background", a.background.map { it.t to it.p }, "background", terms, word, ::proof)
        if (a.changes.isNotEmpty()) {
            item { Heading("What changed") }
            for (c in a.changes) item {
                Column(Modifier.padding(start = Edge, end = Edge, top = 4.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                    Side("Before", c.before, p.before, p.text, proof(c.p)); Side("After", c.after, p.after, p.onAfter, proof(c.p))
                }
            }
        }
        if (a.affected.isNotEmpty()) {
            item { Heading("Who it affects") }
            item { Effects(a.affected, ::proof) }
        }
        said("What people say", a.says, false, terms, word, ::proof)
        lines("Still unknown", a.unknown.map { it to emptyList() }, "unknown", terms, word, ::proof)
        val limits = buildList {
            if (a.oneSide) add("Only documents from ${a.sources.firstOrNull()?.name ?: "one body"} were read for this article.")
            if (a.partial) add("The document was too long to read in full.")
        }
        if (limits.isNotEmpty()) item { Text(limits.joinToString(" "), Modifier.padding(start = Edge, end = Edge, top = 24.dp), style = Type.small, color = p.small) }
        a.sources.firstOrNull()?.let { s -> item { MainButton("Open the original document", "open_source", Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 4.dp)) { openPage(ctx, s.url) } } }
        for (s in a.sources.drop(1)) item { TextLink("${s.name}: ${s.title}", "more_source") { openPage(ctx, s.url) } }
        if (bill != null) item { TextLink("See ${bill.name}", "open_bill") { go("bill/${bill.id}") } }
    }
}

private fun LazyListScope.lines(title: String, all: List<Pair<String, List<Int>>>, tag: String, terms: List<Term>, word: (Term) -> Unit, proof: (List<Int>) -> (() -> Unit)?) {
    val shown = all.filter { it.first.isNotBlank() }; if (shown.isEmpty()) return
    item { Heading(title) }
    shown.forEachIndexed { i, (t, n) -> item { Reading(t, terms, word, tag = "${tag}_$i", onSource = proof(n)) } }
}

private fun LazyListScope.said(title: String, all: List<Said>, exact: Boolean, terms: List<Term>, word: (Term) -> Unit, proof: (List<Int>) -> (() -> Unit)?) {
    if (all.isEmpty()) return
    item { Heading(title) }
    for (s in all) item {
        Column(Modifier.padding(bottom = 6.dp)) {
            Text(s.who, Modifier.padding(horizontal = Edge), style = Type.strong)
            Reading(if (exact) "\u201C${s.t}\u201D" else s.t.replaceFirstChar { it.uppercase() }, terms, word, tag = "said", onSource = proof(s.p))
        }
    }
}

@Composable
private fun Side(title: String, text: String, back: Color, on: Color, proof: (() -> Unit)?) = Column(
    Modifier.fillMaxWidth().clip(Block).background(back).then(if (proof == null) Modifier else Modifier.clickable(onClickLabel = "Show the source", onClick = proof))
        .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 20.dp), Arrangement.spacedBy(10.dp),
) { Text(title, style = Type.title, color = on); Text(text, color = on) }

private val EFFECTS = listOf("loses" to "Lose", "gains" to "Gain", "no change" to "No change", "unclear" to "Not clear")

/** Lose and Gain side by side, as in the final screens; with big text or only one of them, full width. */
@Composable
private fun Effects(all: List<Affected>, proof: (List<Int>) -> (() -> Unit)?) = Column(Modifier.padding(start = Edge, end = Edge, top = 4.dp), Arrangement.spacedBy(8.dp)) {
    val by = all.groupBy { a -> a.effect.takeIf { e -> EFFECTS.any { it.first == e } } ?: "unclear" }
    val pair = listOf("loses", "gains").filter { it in by }
    if (pair.size == 2 && LocalDensity.current.fontScale <= 1.2f)
        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) { for (e in pair) Effect(e, by.getValue(e), Modifier.weight(1f).fillMaxHeight(), proof) }
    else for (e in pair) Effect(e, by.getValue(e), Modifier.fillMaxWidth(), proof)
    for (e in listOf("no change", "unclear")) by[e]?.let { Effect(e, it, Modifier.fillMaxWidth(), proof) }
    if (all.any { it.basis == "our reading" }) {
        val ours = all.filter { it.basis == "our reading" }
        Text(if (ours.size == all.size) "This is our reading. The source does not say it directly." else "Our reading, not stated by the source: ${ours.joinToString("; ") { it.group }}.", Modifier.padding(top = 4.dp), style = Type.small, color = LocalPalette.current.small)
    }
}

@Composable
private fun Effect(effect: String, who: List<Affected>, modifier: Modifier, proof: (List<Int>) -> (() -> Unit)?) {
    val p = LocalPalette.current
    val back = when (effect) { "loses" -> p.lose; "gains" -> p.gain; else -> p.same }; val on = if (effect == "loses" || effect == "gains") p.onBlock else p.text
    val tap = proof(who.flatMap { it.p }.distinct())
    Column(
        modifier.clip(Block).background(back).then(if (tap == null) Modifier else Modifier.clickable(onClickLabel = "Show the source", onClick = tap))
            .padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 18.dp).testTag("effect_$effect"), Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(EFFECTS.first { it.first == effect }.second, style = Type.title, color = on); EffectShape(effect, on)
        }
        for (w in who) { Text(w.group, style = Type.strong, color = on); if (w.why.isNotBlank()) Text(w.why, style = Type.small, color = on) }
    }
}

@Composable
fun BillPage(b: Bill, ed: Edition, back: () -> Unit, go: (String) -> Unit) {
    val p = LocalPalette.current; val ctx = LocalContext.current; val steps = remember(b) { b.steps() }
    val arts = remember(ed, b) { ed.articles.filter { it.bill == b.id } }
    LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = Foot) {
        item { PageBar(back) }
        item { PageTitle(b.name) }
        item {
            val about = listOfNotNull(b.ministry.ifBlank { null }, b.act?.ifBlank { null }?.let { "Act $it" }, if (b.private) "From a member who is not a minister" else null)
            if (about.isNotEmpty()) Text(about.joinToString(". "), Modifier.padding(start = Edge, end = Edge, top = 12.dp, bottom = 10.dp), style = Type.small, color = p.small)
        }
        item { Timeline(steps, p.text, p.small, p.teal, p.rule, Modifier.padding(horizontal = Edge, vertical = 6.dp)) }
        item { Text(nextStep(b), Modifier.padding(horizontal = Edge, vertical = 8.dp).testTag("next_step")) }
        if (b.odd.isNotEmpty()) {
            item { Heading("Dates that do not add up") }
            for (o in b.odd) item { Text(oddText(o), Modifier.padding(horizontal = Edge, vertical = 6.dp)) }
        }
        if (arts.isNotEmpty()) {
            item { Heading("Articles on this bill") }
            for (a in arts) item { Item(a.headline.t, a.summary.t, metaText(meta(a), a.label), "article_${a.id}") { go("article/${a.id}") } }
        }
        item {
            val rs = b.house.startsWith("Rajya")
            MainButton("Open the ${if (rs) "Rajya Sabha" else "Lok Sabha"} bill list", "open_house", Modifier.padding(start = Edge, end = Edge, top = 28.dp)) { openPage(ctx, "https://sansad.in/${if (rs) "rs" else "ls"}/legislation/bills") }
        }
    }
}

/** Where the bill stands. States only what the stage itself means. */
fun nextStep(b: Bill): String = when (b.stage) {
    "Signed" -> "The President has signed it. The Act itself says when it starts to apply."
    "Passed by both Houses" -> "Both Houses have passed it. It becomes law once the President signs it."
    "Passed by Lok Sabha" -> "The Rajya Sabha has not passed it yet."
    "Passed by Rajya Sabha" -> "The Lok Sabha has not passed it yet."
    "With a committee" -> "A committee of members is examining it."
    "Introduced" -> "Neither House has passed it yet."
    "Withdrawn" -> "It was withdrawn and will not become law."
    "Defeated" -> "It was voted down and will not become law."
    else -> b.stage
}
private fun oddText(o: String): String {
    val names = mapOf("ls" to "Lok Sabha", "rs" to "Rajya Sabha", "assent" to "Signing", "committee" to "Committee", "introduced" to "Introduction", "act" to "Act number")
    val k = o.substringBefore(": ", "")
    val s = if (k in names) "${names[k]}: ${o.substringAfter(": ")}" else o.replaceFirstChar { it.uppercase() }
    return Regex("""\d{4}-\d{2}-\d{2}""").replace(s) { niceDate(it.value) ?: it.value }.trimEnd('.') + "."
}

@Composable
fun LessonPage(l: Lesson, ed: Edition, back: () -> Unit, show: (Panel) -> Unit) {
    val p = LocalPalette.current; val ctx = LocalContext.current; val terms = ed.dictionary
    val word: (Term) -> Unit = remember(show) { { t -> show(Panel.Word(t)) } }
    fun paragraphs(t: String) = t.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
    LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = Foot) {
        item { PageBar(back) }
        item { PageTitle(l.title, Modifier.padding(bottom = 10.dp)) }
        if (l.summary.isNotBlank()) item { Reading(l.summary, terms, word) }
        for (part in l.parts) {
            item { Heading(part.heading) }
            for (t in paragraphs(part.t)) item { Reading(t, terms, word) }
        }
        for (v in l.views) {
            item { Heading("As a ${v.who}") }
            if (v.question.isNotBlank()) item { Text(v.question, Modifier.padding(horizontal = Edge, vertical = 4.dp), style = Type.strong) }
            for (t in paragraphs(v.t)) item { Reading(t, terms, word) }
        }
        if (l.sources.isNotEmpty()) {
            item { Heading("Sources") }
            niceDate(l.checked)?.let { d -> item { Text("Checked on $d", Modifier.padding(horizontal = Edge), style = Type.small, color = p.small) } }
            for (s in l.sources) item { TextLink(if (s.title.isBlank()) s.name else "${s.name}: ${s.title}", "lesson_source") { openPage(ctx, s.url) } }
        }
    }
}
