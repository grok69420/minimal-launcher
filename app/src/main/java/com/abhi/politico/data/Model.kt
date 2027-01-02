package com.abhi.politico.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The daily file, as described in the daily run's FORMAT.md. Every field has a default, and unknown fields are ignored. */
@Serializable data class Edition(
    val rev: Long = 0, val made: String = "", val day: String = "",
    val articles: List<Article> = emptyList(),
    val listing: List<Listed> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val billNews: List<BillNews> = emptyList(),
    val dictionary: List<Term> = emptyList(),
    val lessons: List<Lesson> = emptyList(),
) {
    fun article(id: String) = articles.firstOrNull { it.id == id }
    fun newer(a: Article) = a.later?.let { article(it) }?.takeIf { it.id != a.id }
    /** Only from today's file: a saved copy that has left the file carries an old note. */
    fun note(a: Article) = article(a.id)?.note?.ifBlank { null }
    fun bill(id: String?) = id?.let { i -> bills.firstOrNull { it.id == i } }
    fun lesson(id: String?) = id?.let { i -> lessons.firstOrNull { it.id == i } }

    companion object {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = false }
        fun parse(text: String): Edition = json.decodeFromString(serializer(), text).let { e ->
            // Lists on screen need each id once, whatever the file holds.
            e.copy(articles = e.articles.distinctBy { it.id }, listing = e.listing.distinctBy { it.id }, bills = e.bills.distinctBy { it.id },
                lessons = e.lessons.distinctBy { it.id }, dictionary = e.dictionary.distinctBy { it.term })
        }
    }
}

/** A sentence and the numbered passages of the source it rests on. */
@Serializable data class Line(val t: String = "", val p: List<Int> = emptyList())
@Serializable data class Said(val who: String = "", val t: String = "", val p: List<Int> = emptyList())
@Serializable data class Change(val before: String = "", val after: String = "", val p: List<Int> = emptyList())
@Serializable data class Affected(val group: String = "", val effect: String = "", val why: String = "", val p: List<Int> = emptyList(), val basis: String = "")
@Serializable data class SourceDoc(val name: String = "", val title: String = "", val url: String = "", val date: String? = null)
@Serializable data class Passage(val t: String = "", val s: Int = 0)

@Serializable data class Article(
    val id: String = "", val topic: String = "central", val date: String? = null, val added: String = "",
    val kind: String = "news", val label: String? = null, val bill: String? = null,
    val headline: Line = Line(), val summary: Line = Line(),
    val happened: List<Line> = emptyList(), val quotes: List<Said> = emptyList(), val background: List<Line> = emptyList(),
    val changes: List<Change> = emptyList(), val affected: List<Affected> = emptyList(), val says: List<Said> = emptyList(),
    val unknown: List<String> = emptyList(), val terms: List<String> = emptyList(),
    val sources: List<SourceDoc> = emptyList(), val passages: Map<String, Passage> = emptyMap(),
    val partial: Boolean = false, val oneSide: Boolean = false,
    /** Where the article's bill stands now, renewed on every run. */
    val note: String? = null,
    /** The id of a newer article that overtakes this one. */
    val later: String? = null,
)

@Serializable data class Listed(
    val id: String = "", val title: String = "", val url: String = "", val date: String? = null,
    val org: String = "", val topic: String = "central", val added: String = "", val kind: String = "news",
)

@Serializable data class Bill(
    val id: String = "", val name: String = "", val house: String = "", val no: String? = null, val ministry: String = "",
    val topic: String = "central", val stage: String = "", val introduced: String? = null, val ls: String? = null, val rs: String? = null,
    val assent: String? = null, val committee: String? = null, val act: String? = null, val private: Boolean = false,
    val done: List<String> = emptyList(), val odd: List<String> = emptyList(),
) {
    /** The latest date the record shows. */
    val latest: String? get() = listOfNotNull(introduced, ls, rs, assent, committee).maxOrNull()
    /** The date of the stage itself. Null if the record does not show it, never another step's date. */
    val stageDate: String? get() = when (stage) {
        "Introduced" -> introduced
        "With a committee" -> committee
        "Passed by Lok Sabha" -> ls
        "Passed by Rajya Sabha" -> rs
        "Passed by both Houses" -> if (ls != null && rs != null) maxOf(ls, rs) else null
        "Signed" -> assent
        else -> null
    }
}

@Serializable data class BillNews(val id: String = "", val name: String = "", val change: String = "", val day: String = "") {
    /** The run writes "Introduced to Signed" or "New: Introduced"; the row needs only where the bill is now. */
    val now: String get() = change.removePrefix("New: ").substringAfterLast(" to ")
}
@Serializable data class Term(val term: String = "", val means: String = "", val example: String? = null, val lesson: String? = null, val sources: List<SourceDoc> = emptyList())
@Serializable data class Part(val heading: String = "", val t: String = "")
@Serializable data class View(val who: String = "", val question: String = "", val t: String = "")
@Serializable data class Lesson(
    val id: String = "", val title: String = "", val summary: String = "", val parts: List<Part> = emptyList(),
    val views: List<View> = emptyList(), val sources: List<SourceDoc> = emptyList(), val checked: String? = null,
)

/** One dated step of a bill. [date] is null where the House's site shows a date that cannot be right. */
data class Step(val name: String, val date: String?)

fun Bill.steps(): List<Step> = buildList {
    if (introduced != null) add(Step("Introduced", introduced))
    val houses = buildList {
        if (ls != null || "ls" in done) add(Step("Lok Sabha", ls))
        if (rs != null || "rs" in done) add(Step("Rajya Sabha", rs))
    }
    val middle = houses + listOfNotNull(committee?.let { Step("Committee", it) })
    addAll(middle.sortedBy { it.date ?: "9999" })
    if (assent != null || !act.isNullOrBlank()) add(Step("Signed", assent))
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** 2026-08-17 becomes 17 Aug 2026, the one way dates are written in the app. Null if it is not a date. */
fun niceDate(iso: String?): String? {
    val m = Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(iso ?: return null) ?: return null
    val (y, mo, d) = m.destructured
    val month = MONTHS.getOrNull(mo.toInt() - 1) ?: return null
    return "${d.toInt()} $month $y"
}

/** 2026-12-30T07:00:00+05:30 becomes 30 Dec 2026, 07:00. */
fun niceTime(iso: String?): String? {
    val day = niceDate(iso) ?: return null
    val t = Regex("""T(\d{2}:\d{2})""").find(iso!!)?.groupValues?.get(1)
    return if (t == null) day else "$day, $t"
}

fun topicName(topic: String) = when (topic) { "mining" -> "Mining"; "defence" -> "Defence"; else -> "Central" }

/** Only web addresses are ever opened. */
fun safeUrl(url: String?): String? = url?.trim()?.takeIf { Regex("^https?://[^\\s/]+", RegexOption.IGNORE_CASE).containsMatchIn(it) }
