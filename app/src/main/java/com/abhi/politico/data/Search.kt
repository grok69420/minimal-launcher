package com.abhi.politico.data

enum class Kind(val label: String) { Article("Articles"), Bill("Bills"), Listed("Other notices"), Lesson("Lessons"), Term("Dictionary") }
data class Hit(val kind: Kind, val id: String, val title: String, val detail: String)

/** Every typed word must appear. Matches in the title come first, then the newest. */
object Search {
    private fun fold(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

    fun run(ed: Edition, typed: String): List<Hit> {
        val words = fold(typed).split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty() || words.sumOf { it.length } < 2) return emptyList()
        val out = ArrayList<Triple<Int, String, Hit>>()
        fun add(kind: Kind, id: String, title: String, detail: String, date: String?, vararg body: String) {
            val t = fold(title); val b = lazy { fold(body.joinToString(" ") + " " + detail) }
            if (words.all { it in t }) out += Triple(0, date.orEmpty(), Hit(kind, id, title, detail))
            else if (words.all { it in t || it in b.value }) out += Triple(1, date.orEmpty(), Hit(kind, id, title, detail))
        }
        for (a in ed.articles) add(Kind.Article, a.id, a.headline.t, meta(a), a.date,
            a.summary.t, a.happened.joinToString(" ") { it.t }, a.background.joinToString(" ") { it.t }, a.says.joinToString(" ") { it.who + " " + it.t }, a.affected.joinToString(" ") { it.group })
        for (b in ed.bills) add(Kind.Bill, b.id, b.name, stageLine(b), b.latest, b.ministry)
        for (l in ed.listing) add(Kind.Listed, l.id, l.title, meta(l), l.date)
        for (l in ed.lessons) add(Kind.Lesson, l.id, l.title, l.summary, null, l.parts.joinToString(" ") { it.heading + " " + it.t }, l.views.joinToString(" ") { it.t })
        for (t in ed.dictionary) add(Kind.Term, t.term, t.term, t.means, null)
        return out.sortedWith(compareBy<Triple<Int, String, Hit>> { it.third.kind.ordinal }.thenBy { it.first }.thenByDescending { it.second }).map { it.third }
    }
}

/** "Mining. Ministry of Mines, 17 Aug 2026" */
fun meta(a: Article): String = join(topicName(a.topic), a.sources.firstOrNull()?.name.orEmpty(), a.date)
fun meta(l: Listed): String = join(topicName(l.topic), l.org, l.date)
private fun join(topic: String, name: String, date: String?): String {
    val rest = listOfNotNull(name.ifBlank { null }, niceDate(date)).joinToString(", ")
    return if (rest.isEmpty()) topic else "$topic. $rest"
}
fun stageLine(b: Bill): String = listOfNotNull(b.stage.ifBlank { null }, niceDate(b.stageDate)).joinToString(", ")

/** Dictionary words inside a text, longest first and each once: start, end, term. */
fun findTerms(text: String, terms: List<Term>): List<Triple<Int, Int, Term>> {
    val taken = ArrayList<Triple<Int, Int, Term>>()
    for (t in terms.sortedByDescending { it.term.length }) {
        if (t.term.length < 2 || t.means.isBlank()) continue
        var i = text.indexOf(t.term, ignoreCase = true)
        while (i >= 0) {
            val e = i + t.term.length
            val whole = (i == 0 || !text[i - 1].isLetterOrDigit()) && (e == text.length || !text[e].isLetterOrDigit())
            if (whole && taken.none { i < it.second && it.first < e }) { taken += Triple(i, e, t); break }
            i = text.indexOf(t.term, i + 1, ignoreCase = true)
        }
    }
    return taken.sortedBy { it.first }
}
