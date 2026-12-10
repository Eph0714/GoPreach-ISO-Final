package com.emfitsolutions.gopreach.data.repository

import com.emfitsolutions.gopreach.data.model.CreditHourRecord
import com.emfitsolutions.gopreach.data.model.MonthLockedException
import com.emfitsolutions.gopreach.data.model.PlannerDay
import com.emfitsolutions.gopreach.data.model.PreachingActivity
import com.emfitsolutions.gopreach.data.model.PublisherCategory
import com.emfitsolutions.gopreach.data.model.RecordStatus
import com.emfitsolutions.gopreach.data.model.StudyRecordLink
import com.emfitsolutions.gopreach.data.model.Visit
import com.emfitsolutions.gopreach.data.model.VisitOutcome
import com.emfitsolutions.gopreach.data.sync.OfflineFirestoreRepository
import com.emfitsolutions.gopreach.data.sync.RemoteCollections
import com.emfitsolutions.gopreach.domain.DayBounds
import com.emfitsolutions.gopreach.domain.PreachingActivityRules
import com.emfitsolutions.gopreach.platform.nowMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val COLLECTION = "preachingActivities"

/** What the Record Preaching Activity form saves. [id] is made once when the form opens, so saving twice (a double
 * tap, a retry) updates the same record. */
data class ActivityInput(
    val id: String,
    val dayStart: Long,
    val minutes: Int = 0,
    val creditMinutes: Int = 0,
    val creditCategoryId: String? = null,
    val creditNote: String = "",
    val participated: Boolean = true,
    val remarks: String = "",
)

/**
 * Preaching activities of a publisher (see [PreachingActivity]), shared with Ministry Coordinates Tracker. Every
 * change keeps My Planner and the credit-hour records equal to the activities, and is refused for a month that is
 * submitted (or waiting for edit access) or that the Circuit Overseer has received. Returns why a change was not
 * made, or null.
 */
class PreachingActivityRepository(
    private val offline: OfflineFirestoreRepository,
    private val remote: RemoteCollections,
    private val plannerDays: PlannerDayRepository,
    private val credits: CreditHourRecordRepository,
    private val manualCounts: ManualMinistryCountRepository,
    private val visits: VisitRepository,
    private val people: InterestedPersonRepository,
    private val reports: MonthlyReportRepository,
    private val monthLock: MonthLockGuard,
) {
    fun observeAll(): Flow<List<PreachingActivity>> = offline.observeCollection(COLLECTION)

    /** Every record of the publisher, the Recycle Bin's included (see [PreachingActivity.isDeleted]). */
    fun observeForPublisher(publisherPersonId: String): Flow<List<PreachingActivity>> =
        observeAll().map { list -> list.filter { it.publisherPersonId == publisherPersonId } }

    private suspend fun find(id: String): PreachingActivity? = observeAll().first().firstOrNull { it.id == id }

    fun newId(): String = remote.newId(COLLECTION)

    /** One-shot pull of the publisher's records (the Refresh button; the sync engine keeps them current anyway). */
    suspend fun pullOnce(publisherPersonId: String) =
        remote.pullOnce(COLLECTION, PreachingActivity::class, equalTo = "publisherPersonId" to publisherPersonId) { it.id }

    /** Why the publisher can no longer change records of the month of [dayMillis], or null. */
    suspend fun lockReason(publisherPersonId: String, dayMillis: Long): String? {
        try {
            monthLock.requireOpenForPublisher(publisherPersonId, dayMillis)
        } catch (_: MonthLockedException) {
            return PreachingActivityRules.CO_LOCKED
        }
        if (reports.isMonthSubmitted(publisherPersonId, dayMillis)) return PreachingActivityRules.SUBMITTED_LOCKED
        return null
    }

    /** Saves a new activity or the one with [ActivityInput.id]: the time goes into the day's My Planner total (only the
     * difference when edited or moved), the credit hours into the activity's credit-hour record. */
    suspend fun save(publisherPersonId: String, category: PublisherCategory?, input: ActivityInput): String? {
        val ds = DayBounds.of(input.dayStart).startInclusive
        val today = DayBounds.of(nowMillis()).startInclusive
        val existing = find(input.id)
        // A record in the Recycle Bin no longer counts anywhere: restoring it adds everything again.
        val old = existing?.takeUnless { it.isDeleted }
        if (old != null && old.publisherPersonId != publisherPersonId) return "Only the publisher who recorded this activity can change it."
        val pioneer = com.emfitsolutions.gopreach.domain.MonthlyReportCalculator.isPioneerCategory(category)
        val dayMinutes = plannerDays.observeDay(publisherPersonId, ds).first()?.totalMinutes ?: 0
        val oldMinutes = if (old != null && old.dayStart == ds) old.minutes else 0
        PreachingActivityRules.validate(
            pioneer = pioneer,
            dayStart = ds,
            today = today,
            minutes = input.minutes,
            creditMinutes = input.creditMinutes,
            creditCategoryId = input.creditCategoryId,
            participated = input.participated,
            remarks = input.remarks,
            bibleStudies = existing?.bibleStudies ?: 0,
            dayMinutesWithoutThis = dayMinutes - oldMinutes,
        )?.let { return it }
        lockReason(publisherPersonId, ds)?.let { return it }
        if (old != null && old.dayStart != ds) lockReason(publisherPersonId, old.dayStart)?.let { return it }

        val minutes = if (pioneer) input.minutes else 0
        val credit = if (pioneer) input.creditMinutes else 0
        val now = nowMillis()

        // Credit hours: one credit-hour record per activity.
        var creditId = existing?.creditRecordId
        if (credit > 0) {
            val id = creditId ?: remote.newId("creditHourRecords")
            creditId = id
            val current = credits.observeAll().first().firstOrNull { it.id == id }
            credits.save(
                (current ?: CreditHourRecord(createdAt = now, createdByPersonId = publisherPersonId)).copy(
                    id = id,
                    publisherPersonId = publisherPersonId,
                    plannerDayId = PlannerDay.idFor(publisherPersonId, ds),
                    dayStart = ds,
                    categoryId = input.creditCategoryId.orEmpty(),
                    hours = credit / 60,
                    minutes = credit % 60,
                    note = input.creditNote.trim().ifBlank { null },
                    updatedAt = now,
                ),
            )
        } else if (creditId != null) {
            if (old != null) credits.delete(creditId)
            creditId = null
        }

        // The time, into My Planner: only the difference.
        if (old != null && old.dayStart != ds) {
            plannerDays.addMinutes(publisherPersonId, old.dayStart, -old.minutes)
            plannerDays.addMinutes(publisherPersonId, ds, minutes)
        } else {
            val delta = minutes - (old?.minutes ?: 0)
            if (delta != 0) plannerDays.addMinutes(publisherPersonId, ds, delta)
        }

        // The Bible Study sessions recorded with the activity (in MCT) follow it to a new date; a restored one gets
        // its sessions back on the records that are still the publisher's Bible Studies.
        val links = when {
            existing == null -> null
            existing.isDeleted -> restoreSessions(publisherPersonId, existing.studyRecords, ds)
            old != null && old.dayStart != ds -> moveSessions(old.studyRecords, ds)
            else -> existing.studyRecords
        }

        val remarks = input.remarks.trim()
        val saved = (existing ?: PreachingActivity(createdAt = now, source = PreachingActivity.SOURCE_GOPREACH)).copy(
            id = input.id,
            publisherPersonId = publisherPersonId,
            dayStart = ds,
            category = category?.name,
            minutes = minutes,
            creditMinutes = credit,
            creditCategoryId = if (credit > 0) input.creditCategoryId else null,
            creditNote = if (credit > 0) input.creditNote.trim().ifBlank { null } else null,
            creditRecordId = creditId,
            studyCountId = existing?.studyCountId?.takeUnless { existing.isDeleted },
            studyRecords = links,
            bibleStudies = (existing?.typedStudies ?: 0) + links.orEmpty().size,
            participated = if (pioneer) minutes > 0 else input.participated,
            remarks = remarks.ifBlank { null },
            status = null,
            deletedAt = null,
            deletedByPersonId = null,
            updatedAt = now,
        )
        offline.save(COLLECTION, saved.id, saved)
        return null
    }

    /** Moves an activity to the Recycle Bin: its time comes off My Planner, its credit-hour record and its Bible
     * Study sessions go. Restore brings them back. */
    suspend fun delete(publisherPersonId: String, id: String): String? {
        val a = find(id)?.takeUnless { it.isDeleted } ?: return null
        if (a.publisherPersonId != publisherPersonId) return "Only the publisher who recorded this activity can delete it."
        lockReason(publisherPersonId, a.dayStart)?.let { return it }
        if (a.minutes != 0) plannerDays.addMinutes(publisherPersonId, a.dayStart, -a.minutes)
        a.creditRecordId?.let { credits.delete(it) }
        a.studyCountId?.let { manualCounts.delete(it) }
        for (l in a.links) l.visitId?.let { visits.delete(l.recordId, it) }
        val now = nowMillis()
        offline.save(
            COLLECTION, a.id,
            a.copy(
                status = PreachingActivity.STATUS_DELETED, deletedAt = now, deletedByPersonId = publisherPersonId,
                origin = a.origin ?: (a.source ?: PreachingActivity.SOURCE_GOPREACH), updatedAt = now,
            ),
        )
        return null
    }

    /** Deletes the My Planner time of a day that no activity accounts for (the timer, the Day tab): it comes off the
     * day and goes to the Recycle Bin as a deleted activity, from where it can be restored. */
    suspend fun deletePlannerTime(publisherPersonId: String, dayStart: Long, minutes: Int): String? {
        if (minutes <= 0) return null
        lockReason(publisherPersonId, dayStart)?.let { return it }
        val ds = DayBounds.of(dayStart).startInclusive
        val ofActivities = observeForPublisher(publisherPersonId).first().filter { !it.isDeleted && it.dayStart == ds }.sumOf { it.minutes }
        val day = plannerDays.observeDay(publisherPersonId, ds).first()?.totalMinutes ?: 0
        if (day - ofActivities < minutes) return PreachingActivityRules.CHANGED
        bin(publisherPersonId, PreachingActivity(dayStart = ds, minutes = minutes, participated = true, origin = "GoPreach My Planner time"))
        plannerDays.addMinutes(publisherPersonId, ds, -minutes)
        return null
    }

    /** Deletes a credit-hour record that belongs to no activity (it goes to the Recycle Bin the same way). */
    suspend fun deleteCredit(publisherPersonId: String, record: CreditHourRecord): String? {
        val ds = record.resolvedDayStart()
        lockReason(publisherPersonId, ds)?.let { return it }
        if (record.publisherPersonId != publisherPersonId) return "Only the publisher who recorded this can delete it."
        bin(
            publisherPersonId,
            PreachingActivity(
                dayStart = ds, creditMinutes = record.totalMinutes, creditCategoryId = record.categoryId,
                creditNote = record.note, participated = false, origin = "GoPreach credit hours",
            ),
        )
        credits.delete(record.id)
        return null
    }

    private suspend fun bin(publisherPersonId: String, data: PreachingActivity) {
        val now = nowMillis()
        val id = remote.newId(COLLECTION)
        offline.save(
            COLLECTION, id,
            data.copy(
                id = id, publisherPersonId = publisherPersonId, status = PreachingActivity.STATUS_DELETED, deletedAt = now,
                deletedByPersonId = publisherPersonId, source = PreachingActivity.SOURCE_GOPREACH, createdAt = now, updatedAt = now,
            ),
        )
    }

    /** Puts a record of the Recycle Bin back (under the same rules as recording it). */
    suspend fun restore(publisherPersonId: String, category: PublisherCategory?, id: String): String? {
        val a = find(id)?.takeIf { it.isDeleted } ?: return null
        if (a.publisherPersonId.isNotEmpty() && a.publisherPersonId != publisherPersonId) return "Only the publisher who recorded this activity can restore it."
        // A record restored under another category: a Pioneer's time stays time; a non-Pioneer's day stays "Yes".
        return save(
            publisherPersonId, category,
            ActivityInput(
                id = a.id,
                dayStart = a.dayStart,
                minutes = a.minutes,
                creditMinutes = a.creditMinutes,
                creditCategoryId = a.creditCategoryId,
                creditNote = a.creditNote.orEmpty(),
                participated = a.participated || a.minutes > 0,
                remarks = a.remarks.orEmpty(),
            ),
        )
    }

    /** Removes a record from the Recycle Bin for good (asked for explicitly). */
    suspend fun purge(publisherPersonId: String, id: String) {
        val a = find(id)?.takeIf { it.isDeleted } ?: return
        if (a.publisherPersonId.isNotEmpty() && a.publisherPersonId != publisherPersonId) return
        offline.delete(COLLECTION, a.id)
    }

    /** When a session on [dayStart] is recorded: midday, inside the day whatever the time zone. */
    private fun sessionTime(dayStart: Long): Long = dayStart + 12 * 60 * 60 * 1000L

    private suspend fun moveSessions(links: List<StudyRecordLink>?, dayStart: Long): List<StudyRecordLink>? {
        if (links == null) return null
        val all = visits.observeAllVisits().first()
        for (l in links) {
            val v = l.visitId?.let { id -> all.firstOrNull { it.id == id && it.interestedPersonId == l.recordId } } ?: continue
            visits.save(v.copy(visitDate = sessionTime(dayStart), visitTime = sessionTime(dayStart)))
        }
        return links
    }

    private suspend fun restoreSessions(publisherPersonId: String, links: List<StudyRecordLink>?, dayStart: Long): List<StudyRecordLink>? {
        if (links == null) return null
        val records = people.observeAll().first()
        val now = nowMillis()
        return links.mapNotNull { l ->
            val p = records.firstOrNull { it.id == l.recordId } ?: return@mapNotNull null
            if (p.status != RecordStatus.ACTIVE || p.publisherPersonId != publisherPersonId) return@mapNotNull null
            val saved = visits.save(
                Visit(
                    interestedPersonId = p.id,
                    visitDate = sessionTime(dayStart),
                    visitTime = sessionTime(dayStart),
                    outcome = VisitOutcome.NEXT_TOPIC,
                    publisherPersonId = publisherPersonId,
                    createdAt = now,
                    createdByPersonId = publisherPersonId,
                    stageAtVisit = p.pipelineStage,
                ),
            )
            l.copy(visitId = saved.id, name = p.name.ifBlank { l.name })
        }
    }

}
