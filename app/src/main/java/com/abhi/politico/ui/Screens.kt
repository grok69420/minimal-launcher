package com.abhi.politico.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.abhi.politico.BuildConfig
import com.abhi.politico.data.Article
import com.abhi.politico.data.Bill
import com.abhi.politico.data.ContentState
import com.abhi.politico.data.Edition
import com.abhi.politico.data.Hit
import com.abhi.politico.data.Kind
import com.abhi.politico.data.Listed
import com.abhi.politico.data.ReaderCode
import com.abhi.politico.data.SavedArticle
import com.abhi.politico.data.Search
import com.abhi.politico.data.Shade
import com.abhi.politico.data.Term
import com.abhi.politico.data.TextSize
import com.abhi.politico.data.meta
import com.abhi.politico.data.niceDate
import com.abhi.politico.data.niceTime
import com.abhi.politico.data.stageLine
import com.abhi.politico.data.steps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private val TOPICS = listOf("all" to "All", "mining" to "Mining", "defence" to "Defence")
private fun inTopic(chosen: String, topic: String) = chosen == "all" || chosen == topic
private val Foot = PaddingValues(bottom = 32.dp)

@Composable
private fun fieldColors() = LocalPalette.current.let { p ->
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = p.text, unfocusedTextColor = p.text, focusedBorderColor = p.text, unfocusedBorderColor = p.small, cursorColor = p.text,
        focusedLabelColor = p.text, unfocusedLabelColor = p.small, errorBorderColor = p.wine, errorLabelColor = p.wine, errorSupportingTextColor = p.wine,
    )
}

/** First screen until the code is in. */
@Composable
fun CodeScreen(state: ContentState, enter: (String) -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf<String?>(null) }
    val keys = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.codeRefused) { if (state.codeRefused) wrong = "This code does not open your news. Copy it again from reader-code.txt." }
    fun send() {
        val c = ReaderCode.clean(typed)
        if (ReaderCode.typedRight(c)) { wrong = null; keys?.hide(); enter(c) }
        else wrong = if (c.length != ReaderCode.LENGTH) "The code has 25 letters and numbers. This has ${c.length}." else "One of the letters or numbers is wrong. Compare it with reader-code.txt."
    }
    LazyColumn(Modifier.fillMaxSize().imePadding().testTag("list"), contentPadding = PaddingValues(top = 72.dp, bottom = 32.dp)) {
        item { PageTitle("Enter your reader code") }
        item { Text("Your news is locked so that only you can read it. The code is on your laptop, in the folder .dailyreader, then keys, in the file reader-code.txt.", Modifier.padding(horizontal = Edge, vertical = 16.dp)) }
        item {
            OutlinedTextField(
                typed, { typed = it.take(60); wrong = null }, Modifier.fillMaxWidth().padding(horizontal = Edge).testTag("code"),
                label = { Text("Reader code", style = Type.small) }, textStyle = Type.body, singleLine = true, isError = wrong != null,
                supportingText = { Text(wrong ?: state.problem.orEmpty(), Modifier.testTag("code_problem"), style = Type.small) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { send() }), shape = Block, colors = fieldColors(),
            )
        }
        item { MainButton(if (state.checking) "Opening" else "Open the news", "send_code", Modifier.padding(horizontal = Edge, vertical = 16.dp), enabled = !state.checking && typed.isNotBlank()) { send() } }
    }
}

/** When the news was last brought up to date, and what is wrong if it is late. */
@Composable
private fun Updated(state: ContentState) {
    val ed = state.edition; val p = LocalPalette.current
    val days = remember(ed) { runCatching { ChronoUnit.DAYS.between(LocalDate.parse(ed?.made?.take(10)), LocalDate.now()) }.getOrDefault(0) }
    val made = niceTime(ed?.made)
    Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(4.dp)) {
        if (made != null) Text("Updated $made", style = Type.small, color = p.small)
        if (days >= 2) Text(state.problem ?: "Nothing has arrived for $days days. Check that the laptop is on.", style = Type.small, color = p.wine)
    }
}

@Composable
fun TodayScreen(state: ContentState, go: (String) -> Unit) {
    var topic by rememberSaveable { mutableStateOf("all") }
    val ed = state.edition; val ctx = LocalContext.current
    val arts = remember(ed, topic) { ed?.articles.orEmpty().filter { inTopic(topic, it.topic) }.sortedByDescending { it.added } }
    val listed = remember(ed, topic) { ed?.listing.orEmpty().filter { inTopic(topic, it.topic) }.sortedByDescending { it.date ?: it.added } }
    val lead = arts.firstOrNull()
    LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = Foot) {
        item { TabHeader("Today", go) }
        item { Updated(state) }
        item { Choices(TOPICS, topic, "topic") { topic = it } }
        if (ed == null) item { Nothing(state.problem ?: if (state.checking) "Getting the news." else "No news on this phone yet.") }
        else if (lead == null) item { Nothing(if (topic == "all") "No articles in the last 60 days." else "No ${topic} articles in the last 60 days.") }
        if (lead != null) {
            item(key = "lead") { Lead(lead, ed?.bill(lead.bill)) { go("article/${lead.id}") } }
            var day = lead.added
            for (a in arts.drop(1)) {
                if (a.added != day) { day = a.added; val shown = niceDate(day); if (shown != null) item(key = "day_$day") { Heading(shown) } }
                item(key = a.id) { ArticleItem(a) { go("article/${a.id}") } }
            }
        }
        if (listed.isNotEmpty()) {
            item { Heading("Also published") }
            items(listed.take(40), key = { "l_" + it.id }) { l -> ListedItem(l) { openPage(ctx, l.url) } }
        }
    }
}

@Composable
private fun Lead(a: Article, bill: Bill?, open: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 15.dp).background(p.lead).clickable(role = Role.Button, onClick = open)
            .padding(start = Edge, end = Edge, top = 24.dp, bottom = 26.dp).testTag("lead"), Arrangement.spacedBy(12.dp),
    ) {
        Text(a.headline.t, style = Type.head, color = p.onLead)
        val steps = remember(bill) { bill?.steps().orEmpty() }
        if (steps.size > 1) Timeline(steps, p.onLead, p.leadSmall, p.leadTeal, p.leadRule)
        if (a.summary.t.isNotBlank()) Text(a.summary.t, style = Type.body, color = p.onLead)
        Text(metaText(meta(a), a.label, p.leadWine), style = Type.small, color = p.leadSmall)
    }
}

@Composable private fun ArticleItem(a: Article, open: () -> Unit) = Item(a.headline.t, a.summary.t, metaText(meta(a), a.label), "article_${a.id}", open)
@Composable private fun ListedItem(l: Listed, open: () -> Unit) = Item(l.title, null, AnnotatedString(meta(l)), "listed_${l.id}", open)

@Composable
private fun BillItem(b: Bill, open: () -> Unit) = Column(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).padding(horizontal = Edge, vertical = 13.dp).testTag("bill_${b.id}"), Arrangement.spacedBy(4.dp),
) {
    val p = LocalPalette.current
    Text(b.name, style = Type.title)
    val stopped = b.stage == "Withdrawn" || b.stage == "Defeated"
    Text(stageLine(b), style = Type.small, color = if (stopped) p.wine else p.teal, fontWeight = FontWeight.SemiBold)
    if (b.ministry.isNotBlank()) Text(b.ministry, style = Type.small, color = p.small)
}

private val KINDS = listOf("bills" to "Bills", "order" to "Orders", "notice" to "Gazette notices", "tender" to "Tenders")

@Composable
fun TrackerScreen(state: ContentState, go: (String) -> Unit) {
    var topic by rememberSaveable { mutableStateOf("all") }
    var kind by rememberSaveable { mutableStateOf("bills") }
    var private by rememberSaveable { mutableStateOf(false) }
    val ed = state.edition; val ctx = LocalContext.current
    val bills = remember(ed, topic) { ed?.bills.orEmpty().filter { inTopic(topic, it.topic) }.sortedByDescending { it.latest.orEmpty() } }
    val moved = remember(ed, topic) {
        val since = runCatching { LocalDate.parse(ed?.made?.take(10)).minusDays(7).toString() }.getOrDefault("9999")
        ed?.billNews.orEmpty().filter { it.day >= since && inTopic(topic, ed?.bill(it.id)?.topic ?: "central") }.distinctBy { it.id }
    }
    LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = Foot) {
        item { TabHeader("Tracker", go) }
        item { Choices(TOPICS, topic, "topic") { topic = it } }
        item { Choices(KINDS, kind, "kind") { kind = it } }
        if (ed == null) item { Nothing(state.problem ?: "No news on this phone yet.") }
        else if (kind == "bills") {
            if (moved.isNotEmpty()) {
                item { Heading("Moved this week") }
                items(moved, key = { "m_" + it.id }) { m -> Item(m.name, m.now, niceDate(m.day)?.let(::AnnotatedString), "moved_${m.id}") { if (ed.bill(m.id) != null) go("bill/${m.id}") } }
                item { Heading("All bills") }
            }
            val shown = bills.filter { private || !it.private }; val hidden = bills.size - shown.size
            if (shown.isEmpty()) item { Nothing("No bills to show here.") }
            items(shown, key = { it.id }) { b -> BillItem(b) { go("bill/${b.id}") } }
            if (hidden > 0) item { TextLink("Show $hidden bills from members who are not ministers", "show_private") { private = true } }
        } else {
            val arts = ed.articles.filter { it.kind == kind && inTopic(topic, it.topic) }; val rest = ed.listing.filter { it.kind == kind && inTopic(topic, it.topic) }
            if (arts.isEmpty() && rest.isEmpty()) item { Nothing("None found in the last 60 days.") }
            items(arts, key = { it.id }) { a -> ArticleItem(a) { go("article/${a.id}") } }
            items(rest, key = { "l_" + it.id }) { l -> ListedItem(l) { openPage(ctx, l.url) } }
        }
    }
}

@Composable
fun LearnScreen(state: ContentState, go: (String) -> Unit) = LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = Foot) {
    val lessons = state.edition?.lessons.orEmpty()
    item { TabHeader("Learn", go) }
    if (lessons.isEmpty()) item { Nothing("No lessons have arrived yet.") }
    items(lessons, key = { it.id }) { l -> Item(l.title, l.summary, null, "lesson_${l.id}") { go("lesson/${l.id}") } }
}

@Composable
fun DictionaryScreen(state: ContentState, go: (String) -> Unit, onTerm: (Term) -> Unit) {
    val terms = remember(state.edition) { state.edition?.dictionary.orEmpty().filter { it.means.isNotBlank() }.sortedBy { it.term.lowercase() } }
    LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = Foot) {
        item { TabHeader("Dictionary", go) }
        if (terms.isEmpty()) item { Nothing("No words have arrived yet.") }
        items(terms, key = { it.term }) { t -> Item(t.term, t.means, null, "term_${t.term}") { onTerm(t) } }
    }
}

@Composable
fun SavedScreen(saved: List<SavedArticle>, back: () -> Unit, go: (String) -> Unit) = LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = Foot) {
    item { PageBar(back) }
    item { PageTitle("Saved articles", Modifier.padding(bottom = 12.dp)) }
    if (saved.isEmpty()) item { Nothing("Nothing saved. Use the bookmark at the top of an article to keep it here.") }
    items(saved, key = { it.article.id }) { s -> ArticleItem(s.article) { go("article/${s.article.id}") } }
}

@Composable
fun SearchScreen(ed: Edition?, back: () -> Unit, go: (String) -> Unit, onTerm: (Term) -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }; val ctx = LocalContext.current; val keys = LocalSoftwareKeyboardController.current
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!asked) { asked = true; runCatching { focus.requestFocus() } } }
    val hits by produceState<List<Hit>?>(null, ed, typed) { value = if (typed.isBlank() || ed == null) null else withContext(Dispatchers.Default) { Search.run(ed, typed) } }
    LazyColumn(Modifier.fillMaxSize().imePadding().testTag("list"), contentPadding = Foot) {
        item { PageBar(back) }
        item {
            OutlinedTextField(
                typed, { typed = it.take(100) }, Modifier.fillMaxWidth().padding(horizontal = Edge).focusRequester(focus).testTag("search_field"),
                label = { Text("Search everything", style = Type.small) }, textStyle = Type.body, singleLine = true, shape = Block, colors = fieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keys?.hide() }),
            )
        }
        val found = hits
        if (found != null && typed.trim().length >= 2) {
            if (found.isEmpty()) item { Nothing("Nothing matches \u201C${typed.trim()}\u201D.") }
            for (k in Kind.entries) group(k, found.filter { it.kind == k }.take(30)) { h ->
                keys?.hide()
                when (k) {
                    Kind.Article -> go("article/${h.id}"); Kind.Bill -> go("bill/${h.id}"); Kind.Lesson -> go("lesson/${h.id}")
                    Kind.Listed -> openPage(ctx, ed?.listing?.firstOrNull { it.id == h.id }?.url)
                    Kind.Term -> ed?.dictionary?.firstOrNull { it.term == h.id }?.let(onTerm)
                }
            }
        }
    }
}
private fun LazyListScope.group(kind: Kind, hits: List<Hit>, open: (Hit) -> Unit) {
    if (hits.isEmpty()) return
    item(key = kind.name) { Heading(kind.label) }
    items(hits, key = { kind.name + it.id }) { h -> Item(h.title, null, AnnotatedString(h.detail), "hit_${h.id}") { open(h) } }
}

@Composable
fun SettingsScreen(
    state: ContentState, shade: Shade, size: TextSize, newer: Boolean, back: () -> Unit,
    setShade: (Shade) -> Unit, setSize: (TextSize) -> Unit, check: () -> Unit, forget: () -> Unit,
) {
    val ctx = LocalContext.current; val p = LocalPalette.current
    var sure by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = Foot) {
        item { PageBar(back) }
        item { PageTitle("Settings") }
        item { Heading("Text size") }
        item { Choices(TextSize.entries.map { it to it.label }, size, "size", pick = setSize) }
        item { Heading("Colours") }
        item { Choices(Shade.entries.map { it to it.label }, shade, "shade", pick = setShade) }
        item { Heading("News") }
        item {
            Text(niceTime(state.edition?.made)?.let { "The newest edition was made on $it." } ?: "No edition has arrived yet.", Modifier.padding(horizontal = Edge))
        }
        if (state.problem != null) item { Text(state.problem, Modifier.padding(horizontal = Edge, vertical = 8.dp).testTag("problem"), color = if (state.edition == null) p.text else p.wine) }
        item { MainButton(if (state.checking) "Checking" else "Check for new articles", "check", Modifier.padding(horizontal = Edge, vertical = 12.dp), enabled = !state.checking, onClick = check) }
        item { Heading("Reader code") }
        if (!sure) item { TextLink("Remove the code from this phone", "forget") { sure = true } }
        else {
            item { Text("The news on this phone will be deleted. You will need the code from your laptop to open it again.", Modifier.padding(horizontal = Edge, vertical = 8.dp)) }
            item { TextLink("Remove the code and the news", "forget_yes") { sure = false; forget() } }
            item { TextLink("Keep the code", "forget_no") { sure = false } }
        }
        item { Heading("App") }
        item { Text("Version ${BuildConfig.VERSION_NAME}", Modifier.padding(horizontal = Edge)) }
        if (newer) item { TextLink("Open the download page for the new version", "new_version") { openPage(ctx, BuildConfig.DOWNLOAD_PAGE) } }
        item { Text("The typeface is Anek Latin, used under the SIL Open Font License 1.1.", Modifier.padding(start = Edge, end = Edge, top = 8.dp), style = Type.small, color = p.small) }
    }
}
