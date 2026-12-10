package com.emfitsolutions.gopreach.ui.screens.preachingactivity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.emfitsolutions.gopreach.data.model.CreditHourCategory
import com.emfitsolutions.gopreach.data.model.CreditHourRecord
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.ManualMinistryCount
import com.emfitsolutions.gopreach.data.model.PlannerDay
import com.emfitsolutions.gopreach.data.model.PreachingActivity
import com.emfitsolutions.gopreach.data.model.PublisherCategory
import com.emfitsolutions.gopreach.data.model.ReportStatus
import com.emfitsolutions.gopreach.data.model.Visit
import com.emfitsolutions.gopreach.data.repository.ActivityInput
import com.emfitsolutions.gopreach.data.repository.CreditHourCategoryRepository
import com.emfitsolutions.gopreach.data.repository.CreditHourRecordRepository
import com.emfitsolutions.gopreach.data.repository.InterestedPersonRepository
import com.emfitsolutions.gopreach.data.repository.ManualMinistryCountRepository
import com.emfitsolutions.gopreach.data.repository.MonthlyReportRepository
import com.emfitsolutions.gopreach.data.repository.PlannerDayRepository
import com.emfitsolutions.gopreach.data.repository.PreachingActivityRepository
import com.emfitsolutions.gopreach.data.repository.VisitRepository
import com.emfitsolutions.gopreach.domain.DailyRecord
import com.emfitsolutions.gopreach.domain.HistoryPart
import com.emfitsolutions.gopreach.domain.HistoryPartSource
import com.emfitsolutions.gopreach.domain.MonthBounds
import com.emfitsolutions.gopreach.domain.MonthSummary
import com.emfitsolutions.gopreach.domain.MonthlyReportCalculator
import com.emfitsolutions.gopreach.domain.PreachingHistory
import com.emfitsolutions.gopreach.domain.PublisherReportCalculator
import com.emfitsolutions.gopreach.domain.PublisherReportService
import com.emfitsolutions.gopreach.domain.PublisherReportSource
import com.emfitsolutions.gopreach.platform.nowMillis
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

data class PreachingActivityUiState(
    val month: Long = MonthBounds.of(nowMillis()).startInclusive,
    val category: PublisherCategory? = null,
    val days: List<DailyRecord> = emptyList(),
    val summary: MonthSummary = MonthSummary(0, 0, false, 0, 0),
    /** The publisher's Recycle Bin (deleted activities and GoPreach lines), newest first. */
    val bin: List<PreachingActivity> = emptyList(),
    /** Why this month's records can no longer change (submitted, or received by the Circuit Overseer); null: open. */
    val lockReason: String? = null,
    val creditCategories: List<CreditHourCategory> = emptyList(),
    val loading: Boolean = true,
) {
    val isPioneer: Boolean get() = MonthlyReportCalculator.isPioneerCategory(category)
    val locked: Boolean get() = lockReason != null
}

/**
 * Record Preaching Activity and the Preaching History of Send Report: one publisher's activities of a month as daily
 * records, the month's summary, and the Recycle Bin. Every change also brings an Open (draft) report of the month up
 * to date, so the Field Service Report never falls behind what was recorded.
 */
class PreachingActivityViewModel(
    private val activities: PreachingActivityRepository,
    private val plannerDays: PlannerDayRepository,
    private val credits: CreditHourRecordRepository,
    private val manualCounts: ManualMinistryCountRepository,
    private val people: InterestedPersonRepository,
    private val visits: VisitRepository,
    private val creditCategories: CreditHourCategoryRepository,
    private val reportService: PublisherReportService,
    private val reports: MonthlyReportRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(PreachingActivityUiState())
    val state: StateFlow<PreachingActivityUiState> = _state

    private val month = MutableStateFlow(_state.value.month)
    private var publisherPersonId = ""
    private var job: Job? = null

    fun start(publisherPersonId: String, initialMonth: Long? = null) {
        if (initialMonth != null) month.value = MonthBounds.of(initialMonth).startInclusive
        if (this.publisherPersonId == publisherPersonId && job != null) return
        this.publisherPersonId = publisherPersonId
        job?.cancel()
        job = viewModelScope.launch {
            combine(
                reportService.observe(publisherPersonId, month),
                activities.observeForPublisher(publisherPersonId),
                plannerDays.observeForPublisher(publisherPersonId),
                credits.observeForPublisher(publisherPersonId),
                manualCounts.observeForPublisher(publisherPersonId),
                people.observeAll(),
                visits.observeAllForPublisher(publisherPersonId),
                creditCategories.observeAll(),
            ) { flows ->
                val source = flows[0] as PublisherReportSource
                @Suppress("UNCHECKED_CAST") val acts = flows[1] as List<PreachingActivity>
                @Suppress("UNCHECKED_CAST") val days = flows[2] as List<PlannerDay>
                @Suppress("UNCHECKED_CAST") val creditRecords = flows[3] as List<CreditHourRecord>
                @Suppress("UNCHECKED_CAST") val counts = flows[4] as List<ManualMinistryCount>
                @Suppress("UNCHECKED_CAST") val records = flows[5] as List<InterestedPerson>
                @Suppress("UNCHECKED_CAST") val visitList = flows[6] as List<Visit>
                @Suppress("UNCHECKED_CAST") val categories = flows[7] as List<CreditHourCategory>
                val bounds = MonthBounds.of(source.periodMonth)
                val history = PreachingHistory.days(publisherPersonId, bounds, acts, days, creditRecords, counts, records, visitList)
                PreachingActivityUiState(
                    month = source.periodMonth,
                    category = source.category,
                    days = history,
                    summary = PreachingHistory.summary(publisherPersonId, bounds, history, records, visitList, counts),
                    bin = acts.filter { it.isDeleted }.sortedByDescending { it.deletedAt ?: it.updatedAt },
                    lockReason = activities.lockReason(publisherPersonId, source.periodMonth),
                    creditCategories = categories,
                    loading = false,
                )
            }.collect { _state.value = it }
        }
    }

    fun showMonth(periodMonth: Long) {
        month.value = MonthBounds.of(periodMonth).startInclusive
        followDraft(month.value)
    }

    fun newId(): String = activities.newId()

    fun save(input: ActivityInput, previousDayStart: Long?, onDone: (String?) -> Unit) = act(onDone) {
        activities.save(publisherPersonId, _state.value.category, input).also {
            if (it == null) {
                followDraft(input.dayStart)
                if (previousDayStart != null) followDraft(previousDayStart)
            }
        }
    }

    fun delete(part: HistoryPart, onDone: (String?) -> Unit) = act(onDone) {
        when (part.source) {
            HistoryPartSource.ACTIVITY -> part.activity?.let { activities.delete(publisherPersonId, it.id) }
            HistoryPartSource.PLANNER_TIME -> activities.deletePlannerTime(publisherPersonId, part.dayStart, part.minutes)
            HistoryPartSource.CREDIT -> part.credit?.let { activities.deleteCredit(publisherPersonId, it) }
            HistoryPartSource.TYPED_STUDIES -> "Typed Bible Studies are changed in My Planner."
        }.also { if (it == null) followDraft(part.dayStart) }
    }

    /** Deletes every entry of a day (one confirmation for the whole daily record). */
    fun deleteDay(day: DailyRecord, onDone: (String?) -> Unit) = act(onDone) {
        var why: String? = null
        for (p in day.parts.filter { it.source != HistoryPartSource.TYPED_STUDIES }) {
            why = when (p.source) {
                HistoryPartSource.ACTIVITY -> p.activity?.let { activities.delete(publisherPersonId, it.id) }
                HistoryPartSource.PLANNER_TIME -> activities.deletePlannerTime(publisherPersonId, p.dayStart, p.minutes)
                HistoryPartSource.CREDIT -> p.credit?.let { activities.deleteCredit(publisherPersonId, it) }
                HistoryPartSource.TYPED_STUDIES -> null
            }
            if (why != null) break
        }
        followDraft(day.dayStart)
        why
    }

    fun restore(id: String, onDone: (String?) -> Unit) = act(onDone) {
        val dayStart = _state.value.bin.firstOrNull { it.id == id }?.dayStart
        activities.restore(publisherPersonId, _state.value.category, id).also { if (it == null && dayStart != null) followDraft(dayStart) }
    }

    fun purge(id: String) {
        viewModelScope.launch { activities.purge(publisherPersonId, id) }
    }

    private fun act(onDone: (String?) -> Unit, block: suspend () -> String?) {
        viewModelScope.launch {
            val why = runCatching { block() }.getOrElse { it.message ?: "Not saved. Try again." }
            onDone(why)
        }
    }

    /**
     * An Open (draft) report of the month follows the recorded activities: a Pioneer's hours (exact minutes; the
     * half-hour rule makes the hours sent), participation and the Bible Studies. Remarks stay as written. A report that
     * was handed in, or a month the Circuit Overseer received, is never changed. Same rule as Ministry Coordinates
     * Tracker's `followActivities`.
     */
    private fun followDraft(anyMillis: Long) {
        val pid = publisherPersonId
        if (pid.isBlank()) return
        viewModelScope.launch {
            runCatching {
                val periodMonth = MonthBounds.of(anyMillis).startInclusive
                val source = reportService.observe(pid, flowOf(periodMonth), fresh = true).first()
                val report = source.existingReport ?: return@runCatching
                if (report.status != ReportStatus.DRAFT) return@runCatching
                if (activities.lockReason(pid, periodMonth) != null) return@runCatching
                val pioneer = MonthlyReportCalculator.isPioneerCategory(source.category)
                val hours = if (pioneer) PublisherReportCalculator.convertToHours(source.totalMinutes) else 0.0
                val participated = if (pioneer) null else source.totalMinutes > 0 || source.activityParticipation || report.participatedInPreaching == true
                if (report.hoursRendered == hours && report.participatedInPreaching == participated && report.bibleStudiesCount == source.bibleStudies) return@runCatching
                reports.save(
                    report.copy(
                        hoursRendered = hours,
                        participatedInPreaching = participated,
                        bibleStudiesCount = source.bibleStudies,
                        lastEditedByPersonId = pid,
                        lastEditedAt = nowMillis(),
                    ),
                )
            }
        }
    }
}
