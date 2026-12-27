package com.abhi.startuplaw.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The fixed set of case statuses used for filtering. The detailed status text stays on each case. */
enum class StatusKind(val key: String, val label: String) {
    GOOD("good", "Good law"),
    NARROWED("narrowed", "Narrowed"),
    OVERRULED("overruled", "Overruled"),
    PENDING("pending", "Pending");

    companion object {
        fun of(key: String): StatusKind? = entries.firstOrNull { it.key == key.trim().lowercase() }

        /** Reads the status text when a case has no `sk` field. */
        fun fromText(status: String): StatusKind {
            val t = status.lowercase()
            return when {
                "overrul" in t || "supersed" in t || "set aside" in t -> OVERRULED
                "pending" in t || "ongoing" in t || "under appeal" in t || "referred" in t -> PENDING
                "narrow" in t || "disapproved" in t -> NARROWED
                else -> GOOD
            }
        }
    }
}

val LawCase.kind: StatusKind get() = StatusKind.of(sk) ?: StatusKind.fromText(status)

object Freshness {
    /** Pending matters not re-checked for this many days get a "re-check due" flag. */
    const val STALE_DAYS = 90L

    fun parse(date: String): LocalDate? = runCatching { LocalDate.parse(date.trim()) }.getOrNull()

    fun daysSince(date: String, today: LocalDate = LocalDate.now()): Long? =
        parse(date)?.let { ChronoUnit.DAYS.between(it, today) }

    private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    /** The one way a date is written in the app: "7 Dec 2026". Text that is not a date comes back as it is. */
    fun day(date: String): String = parse(date)?.format(DAY) ?: date

    /** "Last checked 7 Dec 2026", or null when the item has no valid date. */
    fun label(date: String): String? = parse(date)?.let { "Last checked " + it.format(DAY) }

    /** A pending case is stale when it has no date or was last checked more than 90 days ago. */
    fun isStalePending(c: LawCase, today: LocalDate = LocalDate.now()): Boolean =
        c.kind == StatusKind.PENDING && (daysSince(c.verified, today)?.let { it > STALE_DAYS } ?: true)
}
