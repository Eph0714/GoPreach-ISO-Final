package com.emfitsolutions.gopreach.domain

import com.emfitsolutions.gopreach.data.model.CreditHourRecord
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.ManualMinistryCount
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.PlannerDay
import com.emfitsolutions.gopreach.data.model.PreachingActivity
import com.emfitsolutions.gopreach.data.model.Visit

/**
 * Time as the Field Service Report pages show it, exactly as recorded (never rounded): "3h", "2h 30 min",
 * "30 min", "0h". The hours sent to the Circuit Overseer still follow [PublisherReportCalculator.convertToHours].
 * Ministry Coordinates Tracker's `formatMinutes` gives the same text.
 */
fun formatDuration(totalMinutes: Int): String {
    val t = totalMinutes.coerceAtLeast(0)
    val h = t / 60
    val m = t % 60
    return when {
        h == 0 -> if (m == 0) "0h" else "$m min"
        m == 0 -> "${h}h"
        else -> "${h}h $m min"
    }
}

/** An hour figure (e.g. a report's 2.5 hours) in the same words: "2h 30 min". */
fun formatHourFigure(hours: Double): String = formatDuration(kotlin.math.round(hours * 60).toInt())

object PreachingActivityRules {
    const val CO_LOCKED = "The Circuit Overseer has received this month. Its records can no longer change."
    const val SUBMITTED_LOCKED = "This month's report has been submitted. To change it, request edit access."
    const val CHANGED = "This record changed meanwhile. Close it and open it again."
    const val DAY_LIMIT = 24 * 60

    /** Why the form cannot be saved, or null. [dayMinutesWithoutThis] is the day's My Planner time without this
     * activity's own. Same rules (and words) as Ministry Coordinates Tracker. */
    fun validate(
        pioneer: Boolean,
        dayStart: Long,
        today: Long,
        minutes: Int,
        creditMinutes: Int,
        creditCategoryId: String?,
        participated: Boolean,
        remarks: String,
        bibleStudies: Int,
        dayMinutesWithoutThis: Int,
    ): String? {
        if (dayStart > today) return "A future date cannot be recorded."
        val time = if (pioneer) minutes else 0
        val credit = if (pioneer) creditMinutes else 0
        if (time < 0 || credit < 0) return "Enter valid hours and minutes."
        if (credit > 0 && creditCategoryId.isNullOrBlank()) return "Choose the credit hours activity."
        val blank = remarks.isBlank()
        if (pioneer && time == 0 && credit == 0 && bibleStudies == 0 && blank) {
            return "Enter the preaching time or credit hours. Bible Studies are counted from your Bible Study visits."
        }
        if (!pioneer && !participated && bibleStudies == 0 && blank) {
            return "Choose Yes, or enter remarks. Bible Studies are counted from your Bible Study visits."
        }
        if (time + credit > DAY_LIMIT || dayMinutesWithoutThis + time > DAY_LIMIT) return "A day cannot have more than 24 hours."
        return null
    }
}

/** Where one entry of a day comes from. */
enum class HistoryPartSource {
    /** A recorded activity (this app or MCT): can be edited and deleted. */
    ACTIVITY,

    /** My Planner time of the day that no activity accounts for (the timer, the Day tab, older entries). */
    PLANNER_TIME,

    /** A credit-hour record that belongs to no activity. */
    CREDIT,

    /** Bible Studies typed in My Planner. */
    TYPED_STUDIES,
}

/** One entry of a daily record. */
data class HistoryPart(
    val dayStart: Long,
    val source: HistoryPartSource,
    val activity: PreachingActivity? = null,
    val credit: CreditHourRecord? = null,
    val minutes: Int = 0,
    val creditMinutes: Int = 0,
    val creditCategoryId: String? = null,
    val bibleStudies: Int = 0,
    val participated: Boolean = false,
    val remarks: String = "",
) {
    val totalMinutes: Int get() = minutes + creditMinutes
    val editable: Boolean get() = source == HistoryPartSource.ACTIVITY
}

/** One date of Preaching History: everything recorded that day as one record, expandable to its entries. */
data class DailyRecord(
    val dayStart: Long,
    val parts: List<HistoryPart>,
    /** The Bible Studies conducted that day (each record once), by name. */
    val studyNames: List<String>,
) {
    val preachingMinutes: Int get() = parts.sumOf { it.minutes }
    val creditMinutes: Int get() = parts.sumOf { it.creditMinutes }
    val totalMinutes: Int get() = preachingMinutes + creditMinutes
    val participated: Boolean get() = parts.any { it.participated || it.minutes > 0 }
    val bibleStudies: Int get() = studyNames.size + parts.sumOf { if (it.source == HistoryPartSource.TYPED_STUDIES) it.bibleStudies else 0 }
    val remarks: List<String> get() = parts.map { it.remarks }.filter { it.isNotBlank() }
}

/** The month at the top of Record Preaching Activity and Send FS Report. Bible Studies are counted once each in the
 * month (the same count the report sends), not added up day by day. */
data class MonthSummary(
    val preachingMinutes: Int,
    val creditMinutes: Int,
    val participated: Boolean,
    val bibleStudies: Int,
    val days: Int,
) {
    val totalMinutes: Int get() = preachingMinutes + creditMinutes
}

/** Builds Preaching History from what the publisher holds: activities, My Planner days, credit-hour records, typed
 * Bible Studies and Bible Study visits. Ministry Coordinates Tracker builds the same records from the same data. */
object PreachingHistory {
    fun days(
        publisherPersonId: String,
        bounds: TimeBounds,
        activities: List<PreachingActivity>,
        plannerDays: List<PlannerDay>,
        credits: List<CreditHourRecord>,
        manualCounts: List<ManualMinistryCount>,
        people: List<InterestedPerson>,
        visits: List<Visit>,
    ): List<DailyRecord> {
        val live = activities.filter { !it.isDeleted && it.publisherPersonId == publisherPersonId && bounds.contains(it.dayStart) }
        val ownedCredits = live.mapNotNull { it.creditRecordId }.toSet()
        val ownedCounts = live.mapNotNull { it.studyCountId }.toSet()
        val parts = mutableListOf<HistoryPart>()
        for (a in live) {
            parts += HistoryPart(
                dayStart = a.dayStart, source = HistoryPartSource.ACTIVITY, activity = a, minutes = a.minutes,
                creditMinutes = a.creditMinutes, creditCategoryId = a.creditCategoryId, participated = a.participated || a.minutes > 0,
                remarks = a.remarks.orEmpty(),
            )
        }
        for (d in plannerDays) {
            if (d.publisherPersonId != publisherPersonId || !bounds.contains(d.dayStart)) continue
            val ofActivities = live.filter { it.dayStart == d.dayStart }.sumOf { it.minutes }
            val extra = d.totalMinutes - ofActivities
            if (extra > 0) {
                parts += HistoryPart(dayStart = d.dayStart, source = HistoryPartSource.PLANNER_TIME, minutes = extra, participated = true, remarks = d.note.orEmpty())
            }
        }
        for (c in credits) {
            val ds = c.resolvedDayStart()
            if (c.publisherPersonId != publisherPersonId || c.id in ownedCredits || !bounds.contains(ds) || c.totalMinutes <= 0) continue
            parts += HistoryPart(dayStart = ds, source = HistoryPartSource.CREDIT, credit = c, creditMinutes = c.totalMinutes, creditCategoryId = c.categoryId, remarks = c.note.orEmpty())
        }
        for (m in manualCounts) {
            if (m.publisherPersonId != publisherPersonId || m.stage != "BIBLE_STUDY" || m.id in ownedCounts || !bounds.contains(m.dayStart) || m.quantity <= 0) continue
            parts += HistoryPart(dayStart = m.dayStart, source = HistoryPartSource.TYPED_STUDIES, bibleStudies = m.quantity)
        }
        // The Bible Studies of each day: every Bible Study record visited that day, once (stage at the visit).
        val names = people.associate { it.id to it.name }
        val studiesByDay = mutableMapOf<Long, List<String>>()
        val studyVisits = visits.filter { v -> bounds.contains(v.visitDate) }
        for ((ds, dayVisits) in studyVisits.groupBy { DayBounds.of(it.visitDate).startInclusive }) {
            val ids = MinistryStatisticsService.visitedPersonIds(publisherPersonId, people, dayVisits, PipelineStage.BIBLE_STUDY, DayBounds.of(ds))
            if (ids.isNotEmpty()) studiesByDay[ds] = ids.map { names[it].orEmpty() }.sortedBy { it.lowercase() }
        }
        val dayStarts = (parts.map { it.dayStart } + studiesByDay.keys).toSet()
        return dayStarts.sortedDescending().map { ds ->
            DailyRecord(
                dayStart = ds,
                parts = parts.filter { it.dayStart == ds }.sortedBy { it.activity?.createdAt ?: 0L },
                studyNames = studiesByDay[ds].orEmpty(),
            )
        }
    }

    /** [days] of one month, summed for the month; [bibleStudies] is the month's unique count plus typed ones. */
    fun summary(
        publisherPersonId: String,
        bounds: TimeBounds,
        days: List<DailyRecord>,
        people: List<InterestedPerson>,
        visits: List<Visit>,
        manualCounts: List<ManualMinistryCount>,
    ): MonthSummary {
        val unique = MinistryStatisticsService.visitedPersonIds(publisherPersonId, people, visits, PipelineStage.BIBLE_STUDY, bounds).size
        val typed = manualCounts.filter { it.publisherPersonId == publisherPersonId && it.stage == "BIBLE_STUDY" && bounds.contains(it.dayStart) }.sumOf { it.quantity }
        return MonthSummary(
            preachingMinutes = days.sumOf { it.preachingMinutes },
            creditMinutes = days.sumOf { it.creditMinutes },
            participated = days.any { it.participated },
            bibleStudies = unique + typed,
            days = days.count { it.parts.isNotEmpty() },
        )
    }
}
