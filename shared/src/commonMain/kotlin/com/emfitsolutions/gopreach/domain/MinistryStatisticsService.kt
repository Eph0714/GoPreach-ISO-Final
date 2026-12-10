package com.emfitsolutions.gopreach.domain

import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.RecordStatus
import com.emfitsolutions.gopreach.data.model.Visit

/**
 * Account/Ministry Statistics spec §1-§15/§51 — "Return Visit and Bible Study
 * statistics are PERSON COUNTS, not VISIT COUNTS," independently recomputed
 * per reporting period (never summed from a smaller one: a Publisher visited
 * five times in a month is still exactly 1, and being 1 in September and 1 in
 * October never becomes 2 for the year — the yearly functions below
 * independently re-scan the whole year, they never add up monthly results).
 *
 * This is the one place every screen that shows a Return Visit/Bible Study
 * number must call through (spec §15) — before this file existed, the exact
 * same "count distinct interestedPersonId" logic was duplicated (correctly,
 * but separately) in [com.emfitsolutions.gopreach.ui.screens.home
 * .PublisherDashboardViewModel] and [com.emfitsolutions.gopreach.ui.screens
 * .reports.ConsolidatedReportViewModel]; both now call these functions
 * instead of re-deriving it themselves, so a future change to the rule only
 * ever needs to happen once.
 *
 * Every function takes already-loaded lists (this app's offline-first Room
 * mirror, never a live network query per call — same calling convention
 * [MonthlyReportCalculator] already uses) and does its own
 * [InterestedPerson.publisherPersonId] filtering internally, matching the
 * spec's own `getDailyUniqueReturnVisits(publisherId, date)`-shaped naming
 * exactly (spec §15) rather than pushing that filter onto every call site.
 */
object MinistryStatisticsService {

    /** Shared by both Return Visit and Bible Study counting — a person in
     * [stage] with at least one [Visit] whose [Visit.visitDate] falls in
     * [bounds], counted once per person no matter how many qualifying visits
     * they have (spec §5-§11's worked examples all key off *visit* dates, not
     * when the person first entered the stage — matches
     * [MonthlyReportCalculator.countBibleStudiesConducted]'s existing
     * definition, which this supersedes/centralizes rather than
     * [com.emfitsolutions.gopreach.ui.screens.home.PublisherDashboardViewModel]'s
     * older Bible Study card, which counted by [InterestedPerson.stageEnteredAt]
     * instead — that dashboard card is updated to call this too, so both
     * numbers agree). [RecordStatus.INACTIVE] (deleted) people are excluded,
     * same as every other qualifying-record rule in this app.
     *
     * Not `private`: also called directly with an arbitrary [TimeBounds]
     * (e.g. [com.emfitsolutions.gopreach.ui.components.DateRange], which
     * implements this same interface) by screens like the Publisher Dashboard
     * that use the app-wide Today/This Week/This Month/This Year/custom
     * selector rather than one of the three fixed Day/Month/Year functions
     * below — same underlying rule either way, just not anchored to a
     * calendar-aligned period. */
    fun uniqueVisitedPersons(
        publisherPersonId: String,
        people: List<InterestedPerson>,
        visits: List<Visit>,
        stage: PipelineStage,
        bounds: TimeBounds,
    ): Int = visitedPersonIds(publisherPersonId, people, visits, stage, bounds).size

    /** The ids behind [uniqueVisitedPersons]. A visit counts under the stage it was made in ([Visit.stageAtVisit], kept
     * by the server from the moment the visit is saved), so a Bible Study visited in November stays counted in November
     * after the householder becomes a Return Visit; an older visit without one counts under the householder's current
     * stage, as before. Ministry Coordinates Tracker's `uniqueVisited` follows the same rule. */
    fun visitedPersonIds(
        publisherPersonId: String,
        people: List<InterestedPerson>,
        visits: List<Visit>,
        stage: PipelineStage,
        bounds: TimeBounds,
    ): Set<String> {
        val current = people
            .asSequence()
            .filter { it.publisherPersonId == publisherPersonId && it.status == RecordStatus.ACTIVE }
            .associate { it.id to it.pipelineStage }
        return visits
            .asSequence()
            .filter { v -> v.interestedPersonId in current && bounds.contains(v.visitDate) && (v.stageAtVisit ?: current[v.interestedPersonId]) == stage }
            .map { it.interestedPersonId }
            .toSet()
    }

    fun getDailyUniqueReturnVisits(publisherPersonId: String, people: List<InterestedPerson>, visits: List<Visit>, date: Long): Int =
        uniqueVisitedPersons(publisherPersonId, people, visits, PipelineStage.RETURN_VISIT, DayBounds.of(date))

    fun getMonthlyUniqueReturnVisits(publisherPersonId: String, people: List<InterestedPerson>, visits: List<Visit>, periodMonthStart: Long): Int =
        uniqueVisitedPersons(publisherPersonId, people, visits, PipelineStage.RETURN_VISIT, MonthBounds.of(periodMonthStart))

    fun getWeeklyUniqueReturnVisits(publisherPersonId: String, people: List<InterestedPerson>, visits: List<Visit>, weekStart: Long): Int =
        uniqueVisitedPersons(publisherPersonId, people, visits, PipelineStage.RETURN_VISIT, WeekBounds.of(weekStart))

    fun getYearlyUniqueReturnVisits(publisherPersonId: String, people: List<InterestedPerson>, visits: List<Visit>, yearStart: Long): Int =
        uniqueVisitedPersons(publisherPersonId, people, visits, PipelineStage.RETURN_VISIT, YearBounds.of(yearStart))

    fun getDailyUniqueBibleStudies(publisherPersonId: String, people: List<InterestedPerson>, visits: List<Visit>, date: Long): Int =
        uniqueVisitedPersons(publisherPersonId, people, visits, PipelineStage.BIBLE_STUDY, DayBounds.of(date))

    fun getMonthlyUniqueBibleStudies(publisherPersonId: String, people: List<InterestedPerson>, visits: List<Visit>, periodMonthStart: Long): Int =
        uniqueVisitedPersons(publisherPersonId, people, visits, PipelineStage.BIBLE_STUDY, MonthBounds.of(periodMonthStart))

    fun getWeeklyUniqueBibleStudies(publisherPersonId: String, people: List<InterestedPerson>, visits: List<Visit>, weekStart: Long): Int =
        uniqueVisitedPersons(publisherPersonId, people, visits, PipelineStage.BIBLE_STUDY, WeekBounds.of(weekStart))

    fun getYearlyUniqueBibleStudies(publisherPersonId: String, people: List<InterestedPerson>, visits: List<Visit>, yearStart: Long): Int =
        uniqueVisitedPersons(publisherPersonId, people, visits, PipelineStage.BIBLE_STUDY, YearBounds.of(yearStart))

    /** Spec §21/§22 — "Return Visit → Edit"/"Bible Study → Edit": one row per
     * unique qualifying person, their *total* recorded visits/activities
     * (not just the ones inside [bounds] — spec's own worked example shows
     * "Visits/Activities: 10" for a person who was visited many times over
     * many months, alongside "Counted: 1" for the period actually being
     * viewed), and [counted] always `1` (spec: "the count is based only on
     * unique Person IDs" — never anything else). The individual visit
     * records themselves are never touched by this — this is a read-only
     * summary over the same data [uniqueVisitedPersons] already counts. */
    data class PersonActivitySummary(
        val interestedPersonId: String,
        val name: String,
        val totalActivities: Int,
        val counted: Int = 1,
        /** Visits/sessions with this person that fall inside the queried
         * bounds — shown beside the name in My Planner's record lists; the
         * person still only ever counts once ([counted]). */
        val periodActivities: Int = 0,
        val lastVisitDateInPeriod: Long? = null,
        val periodMinutes: Int = 0,
    )

    fun personActivitySummaries(
        publisherPersonId: String,
        people: List<InterestedPerson>,
        visits: List<Visit>,
        stage: PipelineStage,
        bounds: TimeBounds,
    ): List<PersonActivitySummary> {
        // The same people [uniqueVisitedPersons] counts: a visit in [bounds] made while the householder was a [stage].
        val counted = visitedPersonIds(publisherPersonId, people, visits, stage, bounds)
        val visitsByPerson = visits.groupBy { it.interestedPersonId }
        return people
            .filter { it.id in counted }
            .map { person ->
                val personVisits = visitsByPerson[person.id].orEmpty()
                val inPeriod = personVisits.filter { bounds.contains(it.visitDate) && (it.stageAtVisit ?: person.pipelineStage) == stage }
                PersonActivitySummary(
                    interestedPersonId = person.id,
                    name = person.name,
                    totalActivities = personVisits.size,
                    periodActivities = inPeriod.size,
                    lastVisitDateInPeriod = inPeriod.maxOfOrNull { it.visitDate },
                    periodMinutes = inPeriod.sumOf { it.timeConsumedMinutes },
                )
            }
            .sortedBy { it.name }
    }
}
