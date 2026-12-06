package com.emfitsolutions.gopreach.domain

import com.emfitsolutions.gopreach.data.model.Visit

/**
 * The "Visited By" names of a record or a visit: typed freely, one or more names. The Ministry Coordinates Tracker
 * tidies them with the same rules (its cleanVisitorNames), so both apps store the same text.
 */
object VisitedBy {
    private val spaces = Regex("\\s+")

    /** Each name trimmed with single spaces, empty entries dropped, several names joined with ", ". */
    fun clean(text: String?): String = names(text).joinToString(", ")

    /** The separate names ("A, B; C" or one per line). */
    fun names(text: String?): List<String> =
        text.orEmpty().split(',', ';', '\n').map { it.trim().replace(spaces, " ") }.filter { it.isNotEmpty() }

    /** The cleaned names, or null when there are none. */
    fun stored(text: String?): String? = clean(text).ifEmpty { null }

    /**
     * What a form saves for [typed], the field having held [before]: the cleaned names; null when it was and stays empty;
     * an empty text when names were removed. The app leaves null fields out when it saves, and the server keeps a field a
     * save leaves out, so only an empty text really clears it.
     */
    fun toSave(typed: String?, before: String?): String? = stored(typed) ?: if (before.isNullOrEmpty()) before else ""

    /**
     * Who visited, for display and reports: the names typed for the visit; for an older visit without them, the
     * visitor GoPreach recorded ([Visit.publisherPersonId], looked up in [names]); null when neither is known.
     */
    fun of(visit: Visit, names: Map<String, String>): String? =
        stored(visit.visitedByNames) ?: names[visit.publisherPersonId]?.trim()?.takeIf { it.isNotEmpty() }
}
