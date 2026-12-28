package com.abhi.startuplaw.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abhi.startuplaw.AppViewModel
import com.abhi.startuplaw.BuildConfig
import com.abhi.startuplaw.data.Freshness
import com.abhi.startuplaw.data.Hit
import com.abhi.startuplaw.data.Kind
import com.abhi.startuplaw.data.StatusKind
import com.abhi.startuplaw.data.kind
import com.abhi.startuplaw.ui.components.FilterPill
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues
import com.abhi.startuplaw.data.Library
import com.abhi.startuplaw.data.Source
import com.abhi.startuplaw.data.Study
import com.abhi.startuplaw.routeFor
import com.abhi.startuplaw.ui.components.EmptyNote
import com.abhi.startuplaw.ui.components.FrostCard
import com.abhi.startuplaw.ui.components.Glyph
import com.abhi.startuplaw.ui.components.Hud
import com.abhi.startuplaw.ui.components.IceButton
import com.abhi.startuplaw.ui.components.Icon
import com.abhi.startuplaw.ui.components.Pill
import com.abhi.startuplaw.ui.components.Screen
import com.abhi.startuplaw.ui.components.SourceLinks
import com.abhi.startuplaw.ui.components.openExternal
import com.abhi.startuplaw.ui.theme.Ice
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun UpdatesScreen(vm: AppViewModel, lib: Library, go: (String) -> Unit, back: () -> Unit) {
    val prog by vm.progress.collectAsStateWithLifecycle()
    val seenAtOpen = remember { prog.seen }
    // Mark as seen when leaving, so "new" badges stay visible while you read.
    DisposableEffect(Unit) { onDispose { vm.markUpdatesSeen(lib.latestUpdateDate) } }
    Screen(title = "Updates", hud = "Checked ${Freshness.day(lib.meta.lastChecked)}", onBack = back) {
        items(lib.updatesSorted, key = { it.id }, contentType = { "update" }) { u ->
            val fresh = u.date > seenAtOpen
            FrostCard(Modifier.fillMaxWidth().testTag("update_${u.id}"), accent = if (fresh) Ice.Amber else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Hud(Freshness.day(u.date), color = if (fresh) Ice.Amber else Ice.Dim, style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.width(8.dp))
                    Hud(u.kind, color = Ice.Dim, style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.weight(1f))
                    if (fresh) Pill("New", Ice.Amber, filled = true)
                }
                Spacer(Modifier.height(8.dp))
                Text(u.title, style = MaterialTheme.typography.titleMedium, color = Ice.Frost)
                Spacer(Modifier.height(4.dp))
                com.abhi.startuplaw.ui.components.LawText(u.summary, MaterialTheme.typography.bodyMedium, Ice.Mist)
                SourceLinks(listOfNotNull(u.src))
            }
        }
    }
}

private val cursorKeys = setOf(
    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.PageUp, Key.PageDown, Key.MoveHome, Key.MoveEnd,
)

@Composable
private fun QueryField(value: String, onChange: (String) -> Unit, placeholder: String, onDone: () -> Unit, tag: String, autoFocus: Boolean, singleLine: Boolean = true) {
    val focus = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (autoFocus) runCatching { focus.requestFocus() } }
    // Compose crashes ("offset is out of bounds") if a cursor key lands after a letter was typed but before the
    // new text is laid out. Track both lengths and drop cursor keys for that one frame. [0] = typed, [1] = laid out.
    val lengths = remember { intArrayOf(value.length, value.length) }
    SideEffect { lengths[0] = value.length }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(Ice.Glass).border(1.dp, Ice.Cyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(placeholder, color = Ice.Dim, style = MaterialTheme.typography.bodyLarge)
        BasicTextField(
            value = value, onValueChange = { v -> v.take(600).let { lengths[0] = it.length; onChange(it) } },
            onTextLayout = { lengths[1] = it.layoutInput.text.length },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ice.Frost),
            cursorBrush = SolidColor(Ice.Cyan), singleLine = singleLine, maxLines = if (singleLine) 1 else 5,
            keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Search else ImeAction.Default),
            keyboardActions = KeyboardActions(onSearch = { kb?.hide(); onDone() }),
            modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { lengths[0] != lengths[1] && (it.key in cursorKeys || it.isCtrlPressed || it.isAltPressed) }
                .focusRequester(focus).semantics { contentDescription = placeholder }.testTag(tag),
        )
    }
}

@Composable
private fun HitCard(lib: Library, h: Hit, go: (String) -> Unit, modifier: Modifier = Modifier) {
    val lookup = com.abhi.startuplaw.ui.components.LocalWordLookup.current
    FrostCard(modifier.fillMaxWidth(), onClick = {
        val t = if (h.kind == com.abhi.startuplaw.data.Kind.Term) lib.termById[h.id] else null
        if (t != null && lookup != null) lookup.open(t.term, t, "") else go(routeFor(h.kind, h.id))
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Hud(h.kind.label, color = Ice.Mist, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.width(8.dp))
            Hud(lib.moduleTitle(h.module), color = Ice.Dim, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Text(h.title, style = MaterialTheme.typography.titleMedium, color = Ice.Frost)
        if (h.snippet.isNotBlank()) Text(h.snippet, style = MaterialTheme.typography.bodyMedium, color = Ice.Mist, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(vm: AppViewModel, lib: Library, go: (String) -> Unit, back: () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    var kindF by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingOnly by rememberSaveable { mutableStateOf(false) }
    var recent by rememberSaveable { mutableStateOf(false) }
    val hits = remember(q, lib) { if (q.isBlank()) emptyList() else vm.index(lib).search(q, 40) }
    Screen(title = "Search", hud = "Whole library · works offline", onBack = back) {
        item(key = "field") { QueryField(q, { q = it }, "e.g. ESOP tax, Tiger Global, drag-along", {}, "search_field", autoFocus = true) }
        if (q.isBlank()) item(key = "sugg") {
            Column {
                Hud("Try", color = Ice.Dim)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("non-compete", "reverse flip", "GAAR", "ESOP", "Press Note 3", "liquidation preference", "DPDP", "Byju").forEach { s ->
                        Box(Modifier.clip(RoundedCornerShape(50)).border(1.dp, Ice.Edge, RoundedCornerShape(50)).clickable(role = Role.Button) { q = s }.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(s, style = MaterialTheme.typography.bodyMedium, color = Ice.Frost)
                        }
                    }
                }
            }
        } else {
            val kinds = hits.map { it.kind }.distinct()
            val shown = hits.filter { h ->
                (kindF == null || h.kind.name == kindF) &&
                    (!pendingOnly || (h.kind == Kind.Case && lib.caseById[h.id]?.kind == StatusKind.PENDING)) &&
                    (!recent || (hitYear(lib, h) ?: 0) >= 2020)
            }
            item(key = "filters") {
                Column {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        item(key = "k-all") { FilterPill("All types", kindF == null, { kindF = null }) }
                        items(kinds, key = { "k-" + it.name }, contentType = { "pill" }) { k ->
                            FilterPill("${k.label} · ${hits.count { it.kind == k }}", kindF == k.name, { kindF = if (kindF == k.name) null else k.name })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        FilterPill("Pending cases", pendingOnly, { pendingOnly = !pendingOnly })
                        FilterPill("Since 2020", recent, { recent = !recent })
                    }
                }
            }
            item(key = "count") { Hud("${shown.size} of ${hits.size} matches", color = Ice.Dim) }
            if (shown.isEmpty()) item(key = "none") { EmptyNote(if (hits.isEmpty()) "No matches. Try fewer words, or ask the tutor." else "No matches with these filters. Clear a filter to see more.") }
            items(shown, key = { it.kind.name + it.id }, contentType = { "hit" }) { h -> HitCard(lib, h, go, Modifier.animateItem()) }
        }
    }
}

private val SUGGESTIONS = listOf(
    "Can investors stop me starting another company?",
    "What happens to ESOPs in a reverse flip?",
    "Is a Mauritius holding company still worth it?",
    "Which term-sheet clauses can cost me control?",
)

@Composable
fun TutorScreen(vm: AppViewModel, lib: Library, go: (String) -> Unit, back: () -> Unit) {
    val online by vm.online.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var q by rememberSaveable { mutableStateOf("") }
    var asked by rememberSaveable { mutableStateOf("") }
    val answer = remember(asked, lib) { if (asked.isBlank()) null else Study.tutor(lib, vm.index(lib), asked) }
    Screen(title = "Ask the tutor", hud = "Notes first · then Claude", onBack = back) {
        item(key = "field") { QueryField(q, { q = it }, "Your question", { if (q.isNotBlank()) asked = q.trim() }, "tutor_field", autoFocus = false, singleLine = false) }
        item(key = "ask") {
            IceButton("Find in library", onClick = { if (q.isNotBlank()) asked = q.trim() }, enabled = q.isNotBlank(), modifier = Modifier.fillMaxWidth().testTag("tutor_find"))
        }
        if (asked.isBlank()) item(key = "sugg") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hud("Try asking", color = Ice.Dim)
                SUGGESTIONS.forEach { s ->
                    FrostCard(Modifier.fillMaxWidth(), onClick = { q = s; asked = s }, padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                        Text(s, style = MaterialTheme.typography.bodyMedium, color = Ice.Frost)
                    }
                }
            }
        }
        if (answer != null) {
            item(key = "claude") {
                FrostCard(Modifier.fillMaxWidth()) {
                    Hud("Explain it with Claude")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (online) "Opens Claude with your question and these ${answer.notes.size} notes, explained simply."
                        else "Offline: the notes below are from your library.",
                        style = MaterialTheme.typography.bodyMedium, color = Ice.Mist,
                    )
                    Spacer(Modifier.height(12.dp))
                    IceButton("Ask Claude", onClick = { openExternal(ctx, Study.claudeUrl(answer.prompt)) }, enabled = online, primary = false, modifier = Modifier.fillMaxWidth().testTag("tutor_claude"))
                }
            }
            item(key = "nh") { Hud(if (answer.notes.isEmpty()) "Not covered in the library notes" else "From the library · ${answer.notes.size} notes", color = Ice.Dim) }
            items(answer.notes, key = { "n-" + it.kind.name + it.id }, contentType = { "hit" }) { h -> HitCard(lib, h, go, Modifier.animateItem()) }
        }
    }
}

@Composable
fun AboutScreen(vm: AppViewModel, lib: Library, back: () -> Unit) {
    val c by vm.content.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val up by vm.update.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    // The same date style as everywhere else, with the time the way this phone shows it.
    val ctx = LocalContext.current
    val fmt = remember { SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(ctx)) "d MMM yyyy, HH:mm" else "d MMM yyyy, h:mm a", Locale.ENGLISH) }
    Screen(title = "Sync & app", hud = "Offline-first · signed updates", onBack = back) {
        item(key = "net") {
            FrostCard(Modifier.fillMaxWidth(), accent = if (online) Ice.Mint else Ice.Amber) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Glyph.Sync, if (online) Ice.Mint else Ice.Amber)
                    Spacer(Modifier.width(10.dp))
                    Hud(if (online) "Online" else "Offline, using the copy on this phone", color = if (online) Ice.Mint else Ice.Amber)
                }
                Spacer(Modifier.height(10.dp))
                Row { Text("Library checked for new law", Modifier.weight(1f), color = Ice.Mist); Text(Freshness.day(lib.meta.lastChecked), color = Ice.Frost) }
                Row { Text("Copy in use", Modifier.weight(1f), color = Ice.Mist); Text(when (c.source) { Source.Bundled -> "Built into app"; Source.Saved -> "Downloaded earlier"; Source.Synced -> "Just downloaded" }, color = Ice.Frost) }
                Row { Text("Last sync", Modifier.weight(1f), color = Ice.Mist); Text(if (c.lastSyncAt == 0L) "Never" else fmt.format(Date(c.lastSyncAt)), color = Ice.Frost) }
                if (c.lastResult.isNotBlank()) Text(c.lastResult, style = MaterialTheme.typography.bodyMedium, color = Ice.Dim, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(12.dp))
                IceButton(if (c.syncing) "Syncing" else "Sync now", onClick = { vm.syncNow() }, enabled = online && !c.syncing, modifier = Modifier.fillMaxWidth().testTag("sync_now"))
            }
        }
        item(key = "app") {
            FrostCard(Modifier.fillMaxWidth()) {
                Hud("App")
                Spacer(Modifier.height(6.dp))
                Row { Text("Version", Modifier.weight(1f), color = Ice.Mist); Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = Ice.Frost) }
                Row { Text("Newer build", Modifier.weight(1f), color = Ice.Mist); Text(if (up.available > 0) "Build ${up.available} ready" else if (up.failed) "Could not check" else "None found", color = Ice.Frost) }
                Spacer(Modifier.height(12.dp))
                IceButton("Check for app update", onClick = { vm.syncNow() }, primary = false, enabled = online, modifier = Modifier.fillMaxWidth())
            }
        }
        item(key = "sec") {
            Text("No account, no tracking: progress stays on this phone. Library downloads are accepted only if signed with this app's key.", style = MaterialTheme.typography.bodyMedium, color = Ice.Dim)
        }
        item(key = "reset") {
            IceButton("Reset my progress", onClick = { confirm = true }, primary = false, color = Ice.Coral, modifier = Modifier.fillMaxWidth())
        }
        item(key = "legal") { Text("Educational only. Not legal or tax advice; for a real decision speak to a lawyer or CA.", style = MaterialTheme.typography.bodyMedium, color = Ice.Dim) }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        containerColor = Ice.Deep, titleContentColor = Ice.Frost, textContentColor = Ice.Mist,
        title = { Text("Reset progress?") },
        text = { Text("This clears lessons learned, stories studied, quiz answers and flashcards on this phone. It can't be undone.") },
        confirmButton = { TextButton(onClick = { vm.resetProgress(); confirm = false }) { Text("Reset", color = Ice.Coral) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = Ice.Frost) } },
    )
}

@Composable
fun GlossaryScreen(vm: AppViewModel, lib: Library, back: () -> Unit) {
    val prog by vm.progress.collectAsStateWithLifecycle()
    val lookup = com.abhi.startuplaw.ui.components.LocalWordLookup.current
    var q by rememberSaveable { mutableStateOf("") }
    val terms = remember(lib, q) {
        val n = q.trim().lowercase()
        lib.glossary.filter { n.isEmpty() || it.term.lowercase().contains(n) || it.aliases.any { a -> a.lowercase().contains(n) } || it.plain.lowercase().contains(n) }
            .sortedBy { it.term.lowercase() }
    }
    val seen = lib.glossary.count { it.id in prog.terms }
    Screen(title = "Glossary", hud = "$seen of ${lib.glossary.size} looked up", onBack = back) {
        item(key = "field") { QueryField(q, { q = it }, "Find a word", {}, "glossary_field", autoFocus = false) }
        items(terms, key = { it.id }, contentType = { "term" }) { t ->
            val got = t.id in prog.terms
            Row(
                Modifier.animateItem().fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp))
                    .clickable { lookup?.open(t.term, t, "") }.testTag("term_${t.id}").padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(t.term, style = MaterialTheme.typography.titleMedium, color = Ice.Frost)
                    Text(t.plain, style = MaterialTheme.typography.bodyMedium, color = Ice.Mist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (got) Box(Modifier.padding(start = 8.dp)) { Icon(Glyph.Check, Ice.Cyan, 18.dp) }
            }
        }
    }
}

/** Year of a search hit where the library knows one: case year, story year, update date. */
fun hitYear(lib: Library, h: Hit): Int? = when (h.kind) {
    Kind.Case -> lib.caseById[h.id]?.year?.takeIf { it > 0 }
    Kind.Story -> lib.stories.firstOrNull { it.id == h.id }?.year?.takeIf { it > 0 }
    Kind.Update -> lib.updates.firstOrNull { it.id == h.id }?.date?.take(4)?.toIntOrNull()
    else -> null
}
