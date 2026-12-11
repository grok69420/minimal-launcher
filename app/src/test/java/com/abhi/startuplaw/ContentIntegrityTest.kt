package com.abhi.startuplaw

import com.abhi.startuplaw.data.Kind
import com.abhi.startuplaw.data.Library
import com.abhi.startuplaw.data.SearchIndex
import com.abhi.startuplaw.data.StatusKind
import com.abhi.startuplaw.ui.screens.caseKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Strict checks on the library that ships inside the APK (CI swaps in the newest signed library first).
 * Every check collects ALL offenders and fails with the full list, so one run shows every problem.
 * Mirrors the hard gate in tools/build_content.py on the content branch.
 */
class ContentIntegrityTest {
    private val raw = File("src/main/assets/content.json").readText()
    private val lib = Library.parse(raw)!!
    private val today = LocalDate.now().toString()
    private val date = Regex("\\d{4}-\\d{2}-\\d{2}")
    private val sks = setOf("good", "narrowed", "overruled", "pending")

    private fun check(what: String, bad: Collection<Any>) {
        if (bad.isNotEmpty()) fail("$what (${bad.size}): ${bad.take(25)}")
    }

    private fun realDate(s: String) = date.matches(s) && runCatching { LocalDate.parse(s) }.isSuccess

    @Test fun sanitizerDropsNothingFromTheShippedLibrary() {
        // If the parser silently drops an item, the phone shows less than was published. Count raw ids.
        fun rawCount(coll: String) = Regex("\"$coll\":\\[").find(raw)?.let { m ->
            var depth = 0; var i = m.range.last; var n = 0; var inStr = false; var esc = false
            while (i < raw.length) {
                val c = raw[i]
                if (inStr) { if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false }
                else when (c) { '"' -> inStr = true; '[', '{' -> { depth++; if (c == '{' && depth == 2) n++ }; ']', '}' -> { depth--; if (depth == 0) break } }
                i++
            }
            n
        } ?: 0
        val got = mapOf("modules" to lib.modules.size, "lessons" to lib.lessons.size, "cases" to lib.cases.size, "gaps" to lib.gaps.size,
            "stories" to lib.stories.size, "traps" to lib.traps.size, "quiz" to lib.quiz.size, "updates" to lib.updates.size, "glossary" to lib.glossary.size)
        check("items dropped by the sanitizer", got.filter { (k, v) -> rawCount(k) != v }.map { (k, v) -> "$k raw=${rawCount(k)} parsed=$v" })
    }

    @Test fun scopeIsLawOnlyAndShapeIsExact() {
        assertEquals(1, lib.schema)
        assertTrue("rev must be stamped", lib.rev > 1_700_000_000)
        check("volumes sharing an order number", lib.modules.groupingBy { it.order }.eachCount().filterValues { it > 1 }.keys)
        check("out-of-scope modules", lib.modules.map { it.id }.filter { it in setOf("gtm", "marketing", "sales") })
        check("out-of-scope lesson ids", lib.lessons.map { it.id }.filter { Regex("^(gtm|mk|sl)\\d+$").matches(it) })
        check("palettes are back", if (raw.contains("\"palettes\":[{")) listOf("palettes") else emptyList())
        check("modules with no lessons", lib.modules.filter { m -> lib.lessons.none { it.module == m.id } }.map { it.id })
        check("modules missing title/vol/blurb", lib.modules.filter { it.title.isBlank() || it.vol.isBlank() || it.blurb.isBlank() }.map { it.id })
        assertEquals("basics", lib.modulesSorted.first().id)
        assertTrue(realDate(lib.meta.lastChecked) && lib.meta.lastChecked <= today)
    }

    @Test fun idsAreUniqueAcrossEverything() {
        val all = listOf(lib.lessons.map { it.id }, lib.cases.map { it.id }, lib.gaps.map { it.id }, lib.stories.map { it.id },
            lib.traps.map { it.id }, lib.quiz.map { it.id }, lib.updates.map { it.id }).flatten()
        check("ids used twice across collections", all.groupingBy { it }.eachCount().filterValues { it > 1 }.keys)
        check("ids with spaces or capitals", all.filter { !Regex("^[a-z0-9][a-z0-9._-]*$").matches(it) })
        check("duplicate glossary ids", lib.glossary.groupingBy { it.id }.eachCount().filterValues { it > 1 }.keys)
        check("duplicate lesson titles", lib.lessons.groupingBy { it.title }.eachCount().filterValues { it > 1 }.keys)
        check("duplicate case names", lib.cases.groupingBy { it.name.lowercase() }.eachCount().filterValues { it > 1 }.keys)
        check("two lessons share a slot in a volume", lib.lessons.groupingBy { it.module to it.order }.eachCount().filterValues { it > 1 }.keys)
    }

    @Test fun everyLessonIsComplete() {
        check("lessons missing title/summary/plain/body/keyPoints", lib.lessons.filter {
            it.title.isBlank() || it.summary.isBlank() || it.plain.isBlank() || it.body.isEmpty() || it.keyPoints.isEmpty()
        }.map { it.id })
        check("lessons with a blank paragraph or key point", lib.lessons.filter { l -> (l.body + l.keyPoints).any { it.isBlank() } }.map { it.id })
        check("lessons without an https source", lib.lessons.filter { l -> l.sources.none { it.isSafe } }.map { it.id })
        check("lessons with a bad or future 'verified' date", lib.lessons.filter { !realDate(it.verified) || it.verified > today }.map { "${it.id}=${it.verified}" })
        check("'In plain words' just repeats the summary", lib.lessons.filter { it.plain.trim() == it.summary.trim() }.map { it.id })
    }

    @Test fun everyCaseMeetsTheAccuracyRule() {
        // Skill §4: full name, citation or case no., court, decision date, holding, URL. Missing → must be marked pending.
        check("cases missing name/court/date/citation/facts/held/why/status", lib.cases.filter { c ->
            listOf(c.name, c.court, c.date, c.citation, c.facts, c.held, c.why, c.status).any { it.isBlank() }
        }.map { it.id })
        check("cases without an https source", lib.cases.filter { it.src?.isSafe != true }.map { it.id })
        check("cases linking to an Indian Kanoon search page", lib.cases.filter { it.src?.u.orEmpty().contains("indiankanoon.org/search") }.map { it.id })
        check("cases with a status kind outside good|narrowed|overruled|pending", lib.cases.filter { it.sk !in sks }.map { "${it.id}=${it.sk}" })
        check("cases with a bad or future 'verified' date", lib.cases.filter { !realDate(it.verified) || it.verified > today }.map { "${it.id}=${it.verified}" })
        val thisYear = LocalDate.now().year
        check("cases with an impossible year", lib.cases.filter { it.year !in 1850..thisYear }.map { "${it.id}=${it.year}" })
        // year = decision year or the reported year in the citation (e.g. decided Nov 1991, reported (1992) 1 SCC).
        check("case year matches neither the decision date nor the citation", lib.cases.filter { c ->
            val y = c.year.toString()
            Regex("\\b(18|19|20)\\d\\d\\b").find(c.date) != null && y !in c.date && y !in c.citation
        }.map { "${it.id}: ${it.date} / ${it.citation} / ${it.year}" })
        check("pending cases whose text says they are settled", lib.cases.filter { it.sk == "pending" && it.status.lowercase().startsWith("good law") }.map { it.id })
        check("overruled cases whose text does not say so", lib.cases.filter { it.sk == "overruled" && StatusKind.fromText(it.status) == StatusKind.GOOD }.map { it.id })
    }

    @Test fun everyLoopholeStoryTrapAndUpdateIsComplete() {
        check("loopholes missing gap/closed/today/status", lib.gaps.filter { listOf(it.gap, it.closed, it.today, it.status).any(String::isBlank) }.map { it.id })
        check("loopholes without an https source", lib.gaps.filter { g -> g.src.none { it.isSafe } }.map { it.id })
        check("loopholes with a bad or future 'verified' date", lib.gaps.filter { !realDate(it.verified) || it.verified > today }.map { it.id })
        check("stories missing what/lesson/outcome or a source", lib.stories.filter { listOf(it.what, it.lesson, it.outcome).any(String::isBlank) || it.src.none { s -> s.isSafe } }.map { it.id })
        check("traps missing looks/risk/ask", lib.traps.filter { listOf(it.looks, it.risk, it.ask).any(String::isBlank) }.map { it.id })
        check("updates with a bad or future date", lib.updates.filter { !realDate(it.date) || it.date > today }.map { "${it.id}=${it.date}" })
        check("updates without an https source or summary", lib.updates.filter { it.src?.isSafe != true || it.summary.isBlank() }.map { it.id })
    }

    @Test fun quizIsFairAndUnambiguous() {
        check("questions with fewer than 4 options", lib.quiz.filter { it.opts.size < 4 }.map { it.id })
        check("questions with duplicate or blank options", lib.quiz.filter { q -> q.opts.map { it.trim().lowercase() }.let { it.toSet().size != it.size || it.any(String::isBlank) } }.map { it.id })
        check("questions without an explanation", lib.quiz.filter { it.why.isBlank() }.map { it.id })
        check("'all/none of the above' (weak questions)", lib.quiz.filter { q -> q.opts.any { Regex("(?i)\\b(all|none) of the above\\b").containsMatchIn(it) } }.map { it.id })
        // The answer must not be guessable from its position or from being the longest option.
        val pos = lib.quiz.groupingBy { it.a }.eachCount()
        val fair = lib.quiz.size / 4.0
        check("answer positions unbalanced", pos.filter { (_, n) -> n > fair * 1.6 || n < fair * 0.4 }.map { (k, n) -> "slot $k used $n times" } +
            (0..3).filter { it !in pos }.map { "slot $it never used" })
        val longest = lib.quiz.count { q -> q.opts[q.a].length > q.opts.filterIndexed { i, _ -> i != q.a }.maxOf { it.length } * 1.15 }
        assertTrue("correct answer is clearly the longest option in $longest of ${lib.quiz.size} questions", longest <= lib.quiz.size * 0.5)
        check("modules with no quiz questions", lib.modules.map { it.id }.filter { m -> lib.quiz.none { it.module == m } && m != "basics" })
    }

    @Test fun everyLinkIsSafeAndWellFormed() {
        val links = lib.lessons.flatMap { it.sources } + lib.cases.mapNotNull { it.src } + lib.gaps.flatMap { it.src } +
            lib.stories.flatMap { it.src } + lib.updates.mapNotNull { it.src }
        check("links that are not plain https URLs", links.filter { !Regex("^https://[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(/\\S*)?$").matches(it.u) }.map { it.u })
        check("links without a label", links.filter { it.t.isBlank() }.map { it.u })
        // Raw count must equal kept count: an unsafe link in the published file is a content bug, not something to hide.
        val rawLinks = Regex("\"u\":\"([^\"]*)\"").findAll(raw).count()
        assertEquals("unsafe links were silently dropped", rawLinks, links.size)
    }

    @Test fun noPlaceholdersOrBrokenText() {
        val texts = buildList {
            lib.lessons.forEach { l -> (listOf(l.title, l.summary, l.plain) + l.body + l.keyPoints).forEach { add(l.id to it) } }
            lib.cases.forEach { c -> listOf(c.name, c.facts, c.held, c.why, c.status).forEach { add(c.id to it) } }
            lib.gaps.forEach { g -> listOf(g.title, g.gap, g.closed, g.today).forEach { add(g.id to it) } }
            lib.glossary.forEach { add(it.id to it.plain) }
            lib.quiz.forEach { q -> (listOf(q.q, q.why) + q.opts).forEach { add(q.id to it) } }
        }
        val bad = Regex("\\b(TODO|TBD|FIXME|lorem ipsum|undefined|NaN|null)\\b|\\[citation needed]|\\{\\{|}}|<[a-z/]+>|\\uFFFD|  ")
        check("placeholder, markup or broken characters", texts.filter { (_, t) -> bad.containsMatchIn(t) }.map { (id, t) -> "$id: ${bad.find(t)!!.value}" })
        check("text with leading/trailing spaces", texts.filter { (_, t) -> t != t.trim() }.map { it.first }.distinct())
        check("unbalanced brackets", texts.filter { (_, t) -> t.count { it == '(' } != t.count { it == ')' } }.map { it.first }.distinct())
    }

    @Test fun glossaryIsUnambiguous() {
        val owner = HashMap<String, String>()
        val clashes = mutableListOf<String>()
        lib.glossary.forEach { t ->
            (t.aliases + t.term).map { it.trim().lowercase() }.toSet().forEach { w ->
                val o = owner.putIfAbsent(w, t.id)
                if (o != null && o != t.id) clashes += "'$w': $o / ${t.id}"
            }
        }
        check("glossary words owned by two terms", clashes)
        val g = lib.glossaryIndex
        check("aliases that do not open their own term", lib.glossary.flatMap { t -> t.aliases.filter { g.lookup(it)?.id != t.id }.map { "${t.id}<-$it" } })
        check("terms (without brackets) that do not open themselves", lib.glossary.filter { '(' !in it.term && g.lookup(it.term)?.id != it.id }.map { it.id })
        check("terms whose meaning is too short to help", lib.glossary.filter { it.plain.trim().length < 25 }.map { it.id })
        check("terms whose meaning just repeats the word", lib.glossary.filter { it.plain.trim().lowercase().removeSuffix(".") == it.term.lowercase() }.map { it.id })
        // Every underlined term found in the lessons resolves to a real glossary entry.
        val found = lib.lessons.flatMap { l -> g.find((l.body + l.keyPoints + l.plain).joinToString(" ")) }
        check("term spans pointing outside the glossary", found.filter { it.term.id !in lib.termById }.map { it.term.id })
    }

    @Test fun searchFindsEveryItemByItsOwnTitle() {
        val idx = SearchIndex(lib)
        fun rank(kind: Kind, id: String, q: String) = idx.search(q, 50).indexOfFirst { it.kind == kind && it.id == id }
        val miss = buildList {
            lib.cases.forEach { if (rank(Kind.Case, it.id, it.name) != 0) add("case ${it.id}") }
            lib.lessons.forEach { if (rank(Kind.Lesson, it.id, it.title) != 0) add("lesson ${it.id}") }
            lib.gaps.forEach { if (rank(Kind.Loophole, it.id, it.title) != 0) add("loophole ${it.id}") }
            lib.stories.forEach { if (rank(Kind.Story, it.id, it.name) != 0) add("story ${it.id}") }
            lib.traps.forEach { if (rank(Kind.Trap, it.id, it.clause) != 0) add("trap ${it.id}") }
            lib.glossary.forEach { r -> rank(Kind.Term, r.id, r.term).let { if (it !in 0 until 20) add("term ${r.id} at $it") } }
        }
        check("items not ranked first when searching their exact title", miss)
        // Every case is also findable by its citation.
        check("cases not in top 3 for their citation", lib.cases.filter { c -> idx.search(c.citation, 3).none { it.id == c.id } }.map { it.id })
    }

    @Test fun relatedCaseKeysAreDistinctWithinAVolume() {
        // A lesson lists cases from its own volume whose key appears in its text; two cases sharing a key would both show.
        check("cases sharing a related-case key in one volume",
            lib.cases.groupBy { it.module to caseKey(it.name) }.filterValues { it.size > 1 }.map { (k, v) -> "$k: ${v.map { it.id }}" })
        check("case keys under 4 characters", lib.cases.filter { caseKey(it.name).length < 4 }.map { it.id })
    }
}
