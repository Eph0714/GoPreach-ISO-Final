package com.emfitsolutions.gopreach.ui.screens.notifications

import com.emfitsolutions.gopreach.platform.SimpleDateFormat
import com.emfitsolutions.gopreach.platform.Locale
import com.emfitsolutions.gopreach.platform.Date
import com.emfitsolutions.gopreach.data.model.Announcement
import com.emfitsolutions.gopreach.data.model.ForwardRequest
import com.emfitsolutions.gopreach.data.model.ForwardRequestStatus
import com.emfitsolutions.gopreach.data.model.HouseholderAssignment
import com.emfitsolutions.gopreach.data.model.HouseholderAssignmentStatus
import com.emfitsolutions.gopreach.data.model.MonthlyReport
import com.emfitsolutions.gopreach.data.model.Person
import com.emfitsolutions.gopreach.data.model.PublisherForwardRequest
import com.emfitsolutions.gopreach.data.model.ReportStatus
import com.emfitsolutions.gopreach.data.model.Schedule
import com.emfitsolutions.gopreach.data.model.ScheduleKind
import com.emfitsolutions.gopreach.data.repository.AnnouncementRepository
import com.emfitsolutions.gopreach.data.repository.ForwardRequestRepository
import com.emfitsolutions.gopreach.data.repository.HouseholderAssignmentRepository
import com.emfitsolutions.gopreach.data.repository.MonthlyReportRepository
import com.emfitsolutions.gopreach.data.repository.NotificationCategory
import com.emfitsolutions.gopreach.data.repository.PersonRepository
import com.emfitsolutions.gopreach.data.repository.PublisherForwardRequestRepository
import com.emfitsolutions.gopreach.data.repository.ScheduleRepository
import com.emfitsolutions.gopreach.ui.components.formatRecordTimestamp
import com.emfitsolutions.gopreach.ui.screens.householderassignment.assignmentLabel
import com.emfitsolutions.gopreach.ui.navigation.Destinations
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

private data class AdminBundle(
    val forwards: List<ForwardRequest>,
    val publisherForwards: List<PublisherForwardRequest>,
    val reports: List<MonthlyReport>,
    val announcements: List<Announcement>,
    val schedules: List<Schedule>,
    val circuitStatuses: List<com.emfitsolutions.gopreach.data.model.CoMonthStatus> = emptyList(),
)

/**
 * "Fix the Notification Sound system" — the item-building half of
 * [NotificationCenterViewModel] (Transfer Request/Announcement/Calendar
 * Schedule/Monthly Report merging), pulled out into a plain injectable
 * singleton so [com.emfitsolutions.gopreach.notifications
 * .NotificationSoundCoordinator] can build the *exact same* list this app's
 * on-screen notification balloon shows, from Application scope — not tied to
 * any Composable's lifecycle, unlike the balloon itself. Having exactly one
 * copy of this filtering logic (rather than the coordinator re-deriving its
 * own idea of "what counts as a pending Transfer Request") is the point:
 * the sound-triggering path and the visible balloon can never silently
 * disagree about what's actually new. [NotificationCenterViewModel] now just
 * delegates to this class; its own public API (used by every screen already)
 * is unchanged.
 */
class NotificationItemsProvider(
    private val forwardRequestRepository: ForwardRequestRepository,
    private val publisherForwardRequestRepository: PublisherForwardRequestRepository,
    private val monthlyReportRepository: MonthlyReportRepository,
    private val announcementRepository: AnnouncementRepository,
    private val scheduleRepository: ScheduleRepository,
    private val personRepository: PersonRepository,
    private val householderAssignmentRepository: HouseholderAssignmentRepository,
    private val coReportRepository: com.emfitsolutions.gopreach.data.repository.CoFieldServiceReportRepository,
    private val groupRepository: com.emfitsolutions.gopreach.data.repository.GroupRepository,
    private val roleAssignmentRepository: com.emfitsolutions.gopreach.data.repository.RoleAssignmentRepository,
    private val drawingRepository: com.emfitsolutions.gopreach.data.repository.TerritoryDrawingRepository,
    private val linkRequestInbox: com.emfitsolutions.gopreach.ui.screens.security.LinkRequestInbox,
) {
    private val periodFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())

    /**
     * Ministry Coordinates Tracker links and "Set up my account" requests waiting for this person, added to [items]: the server lists only the ones they may
     * decide (their own, or of people whose sign-in they manage), for any role, so the same list joins both the officer and the publisher bell. They are never
     * cut by the 50-item limit; tapping one opens Approval Requests.
     */
    private fun withApprovalRequests(items: Flow<List<NotificationItem>>): Flow<List<NotificationItem>> =
        combine(items, linkRequestInbox.requests) { list, requests ->
            val approvals = requests.map { r ->
                NotificationItem(
                    id = "lr_" + r.id,
                    category = NotificationCategory.APPROVAL_REQUEST,
                    title = when {
                        r.purpose == com.emfitsolutions.gopreach.data.repository.LinkRequestPurpose.SIGNUP -> "Username set-up request: ${r.name}"
                        r.self -> "Link your Ministry Coordinates Tracker app?"
                        else -> "Ministry Coordinates Tracker link request: ${r.name}"
                    },
                    subtitle = listOfNotNull(r.congregation, r.device).joinToString(" · ").ifBlank { "Waiting for your approval" },
                    timestamp = r.requestedAtMillis,
                    route = Destinations.LINK_REQUESTS,
                )
            }
            (approvals + list).sortedByDescending { it.timestamp }
        }

    // "House Holder Assignment" — deliberately not part of [itemsForAdmin]'s
    // own bundle: a *sent* assignment has nothing for the sending Service
    // Overseer/Admin/Super-Admin to act on (only the receiving Publisher
    // does, via [itemsForPublisher] below) — the "assignment was accepted/
    // rejected" notification back to the sender is its own separate,
    // resolved-status-diff mechanism in
    // [com.emfitsolutions.gopreach.notifications.NotificationSoundCoordinator]
    // (same shape that class already uses for Forward Request outcomes),
    // not a [NotificationItem] in this pending-items list.
    fun itemsForAdmin(congregationIds: Set<String>?, includeMonthlyReports: Boolean): Flow<List<NotificationItem>> = withApprovalRequests(
        combine(
            combine(
                forwardRequestRepository.observeAll(),
                publisherForwardRequestRepository.observeAll(),
                monthlyReportRepository.observeAll(),
                announcementRepository.observeAll(),
                scheduleRepository.observeAll(),
            ) { forwards, publisherForwards, reports, announcements, schedules ->
                AdminBundle(forwards, publisherForwards, reports, announcements, schedules)
            },
            personRepository.observeAll(),
            coReportRepository.observeStatuses(),
        ) { bundle, people, statuses ->
            buildAdminItems(bundle.copy(circuitStatuses = statuses), people, congregationIds, includeMonthlyReports)
        },
    )

    private fun buildAdminItems(
        bundle: AdminBundle,
        people: List<Person>,
        congregationIds: Set<String>?,
        includeMonthlyReports: Boolean,
    ): List<NotificationItem> {
        val items = mutableListOf<NotificationItem>()

        bundle.forwards
            .filter { it.status == ForwardRequestStatus.PENDING && (congregationIds == null || it.toCongregationId in congregationIds) }
            .forEach { r ->
                items += NotificationItem(
                    id = r.id,
                    category = NotificationCategory.TRANSFER_REQUEST,
                    title = "Transfer Request: ${r.personNameSnapshot}",
                    subtitle = "From ${r.fromPublisherNameSnapshot} · ${r.fromCongregationNameSnapshot}",
                    timestamp = r.requestedAt,
                    route = Destinations.FORWARD_REQUESTS,
                )
            }

        bundle.publisherForwards
            .filter { it.status == ForwardRequestStatus.PENDING && (congregationIds == null || it.congregationId in congregationIds) }
            .forEach { r ->
                items += NotificationItem(
                    id = r.id,
                    category = NotificationCategory.TRANSFER_REQUEST,
                    title = "Transfer Request: ${r.personNameSnapshot}",
                    subtitle = "${r.fromPublisherNameSnapshot} → ${r.toPublisherNameSnapshot}",
                    timestamp = r.requestedAt,
                    route = Destinations.FORWARD_REQUESTS,
                )
            }

        if (includeMonthlyReports) {
            bundle.reports
                .filter { it.status == ReportStatus.SUBMITTED && (congregationIds == null || it.congregationId in congregationIds) }
                .forEach { report ->
                    val publisherName = people.firstOrNull { it.id == report.publisherPersonId }?.fullName ?: "A publisher"
                    items += NotificationItem(
                        id = report.id,
                        category = NotificationCategory.MONTHLY_REPORT,
                        title = "Monthly Report: $publisherName",
                        subtitle = periodFormat.format(Date(report.periodMonth)),
                        timestamp = report.submittedAt ?: report.periodMonth,
                        route = Destinations.manageReportsForMonth(report.periodMonth),
                    )
                }
        }

        // An edit request of a publisher (a sent report they ask to correct): the congregation roles are told of every one of their congregation.
        if (includeMonthlyReports) {
            bundle.reports
                .filter { it.status == ReportStatus.ACCESS_REQUESTED && (congregationIds == null || it.congregationId in congregationIds) }
                .forEach { report -> items += editRequestItem(report, people) }
        }

        // The Circuit Overseer's decisions on a congregation's Circuit Report: received, returned for editing (with the reason), cancelled (with the reason).
        if (includeMonthlyReports) {
            bundle.circuitStatuses
                .filter { it.status in listOf(com.emfitsolutions.gopreach.data.model.CoReportStatus.RECEIVED, com.emfitsolutions.gopreach.data.model.CoReportStatus.RETURNED, com.emfitsolutions.gopreach.data.model.CoReportStatus.CANCELLED) }
                .filter { congregationIds == null || it.congregationId in congregationIds }
                .forEach { st ->
                    val decided = when (st.status) {
                        com.emfitsolutions.gopreach.data.model.CoReportStatus.RECEIVED -> Triple("received by the Circuit Overseer", st.receivedAt, null)
                        com.emfitsolutions.gopreach.data.model.CoReportStatus.RETURNED -> Triple("returned for editing", st.returnedAt, st.returnReason)
                        else -> Triple("cancelled by the Circuit Overseer", st.cancelledAt, st.cancelReason)
                    }
                    items += NotificationItem(
                        id = "co_" + st.id + "_" + st.status.name + "_" + st.version + "_" + (decided.second ?: 0L),
                        category = NotificationCategory.MONTHLY_REPORT,
                        title = "Circuit Report " + decided.first + ": " + periodFormat.format(Date(st.periodMonth)),
                        subtitle = decided.third?.takeIf { it.isNotBlank() }?.let { "Reason: " + it } ?: ("Version " + st.version),
                        timestamp = decided.second ?: st.updatedAt,
                        route = Destinations.FIELD_SERVICE_REPORT,
                    )
                }
        }

        bundle.announcements
            .filter { (congregationIds == null || it.congregationId in congregationIds) && it.notifiable() }
            .forEach { a ->
                items += NotificationItem(
                    id = a.id,
                    category = NotificationCategory.ANNOUNCEMENT,
                    title = "New Announcement: ${a.title}",
                    subtitle = a.notificationPreview(),
                    timestamp = a.publishedAt ?: a.createdAt,
                    route = Destinations.MANAGE_ANNOUNCEMENTS,
                )
            }

        bundle.schedules
            .filter { it.kind == ScheduleKind.CALENDAR_EVENT && (congregationIds == null || it.congregationId in congregationIds) }
            .forEach { s ->
                items += NotificationItem(
                    id = s.id,
                    category = NotificationCategory.CALENDAR_SCHEDULE,
                    title = "New Calendar Event: ${s.title}",
                    subtitle = formatRecordTimestamp(s.startTime),
                    timestamp = s.createdAt,
                    route = Destinations.CALENDAR,
                )
            }

        return items.sortedByDescending { it.timestamp }.take(50)
    }

    private fun editRequestItem(report: com.emfitsolutions.gopreach.data.model.MonthlyReport, people: List<Person>) = NotificationItem(
        id = "er_" + report.id + "_" + (report.accessRequestedAt ?: 0L),
        category = NotificationCategory.MONTHLY_REPORT,
        title = "Edit request: " + (people.firstOrNull { it.id == report.publisherPersonId }?.fullName ?: "A publisher"),
        subtitle = periodFormat.format(Date(report.periodMonth)) + (report.accessRequestReason?.takeIf { it.isNotBlank() }?.let { " · " + it.take(80) } ?: ""),
        timestamp = report.accessRequestedAt ?: report.periodMonth,
        route = Destinations.EDIT_REQUESTS,
    )

    /** The edit requests of the publishers of the FS Group [personId] is an Overseer, Servant or Assistant of (theirs only, never their own). */
    private fun officerEditRequests(personId: String, congregationId: String?): Flow<List<NotificationItem>> =
        combine(groupRepository.observeAll(), roleAssignmentRepository.observeAll(), monthlyReportRepository.observeAll(), personRepository.observeAll()) { groups, roles, reports, people ->
            val slot = com.emfitsolutions.gopreach.ui.screens.groupmodules.officerSlotOf(personId, congregationId, groups) ?: return@combine emptyList()
            val members = com.emfitsolutions.gopreach.ui.screens.groupmodules.groupMemberIds(slot.group, roles)
            reports
                .filter { it.status == ReportStatus.ACCESS_REQUESTED && it.publisherPersonId in members && it.publisherPersonId != personId && it.congregationId == slot.group.congregationId }
                .map { editRequestItem(it, people) }
        }

    /**
     * Territory Map work reminders: a drawing of the person's own FS Group (or one they drew themselves) that is marked To Do or To Continue, with its date
     * on TOMORROW or TODAY. They are rebuilt from the data every time, so one shows up each time the person signs in on those two days (and not before or after),
     * and goes away once the drawing is finished, re-dated or deleted.
     */
    private fun territoryWorkReminders(personId: String): Flow<List<NotificationItem>> =
        combine(drawingRepository.observeAll(), roleAssignmentRepository.observeForPerson(personId)) { drawings, roles ->
            val active = roles.filter { it.status == com.emfitsolutions.gopreach.data.model.RoleAssignmentStatus.ACTIVE && it.groupId != null }
            val myGroupId = (active.firstOrNull { it.resolvedRoleTypeOrNull() is com.emfitsolutions.gopreach.data.model.RoleType.Publisher } ?: active.firstOrNull())?.groupId
            territoryWorkItems(drawings, personId, myGroupId, System.currentTimeMillis())
        }

    fun itemsForPublisher(currentPersonId: String, congregationId: String?): Flow<List<NotificationItem>> = withApprovalRequests(
        combine(
            combine(
                publisherForwardRequestRepository.observeAll(),
                householderAssignmentRepository.observeAll(),
                announcementRepository.observeAll(),
                scheduleRepository.observeAll(),
            ) { a, b, c, d -> listOf(a, b, c, d) },
            officerEditRequests(currentPersonId, congregationId),
            territoryWorkReminders(currentPersonId),
        ) { four, officerRequests, territoryReminders ->
            @Suppress("UNCHECKED_CAST") val publisherForwards = four[0] as List<com.emfitsolutions.gopreach.data.model.PublisherForwardRequest>
            @Suppress("UNCHECKED_CAST") val assignments = four[1] as List<com.emfitsolutions.gopreach.data.model.HouseholderAssignment>
            @Suppress("UNCHECKED_CAST") val announcements = four[2] as List<com.emfitsolutions.gopreach.data.model.Announcement>
            @Suppress("UNCHECKED_CAST") val schedules = four[3] as List<com.emfitsolutions.gopreach.data.model.Schedule>
            val items = mutableListOf<NotificationItem>()
            items += officerRequests
            items += territoryReminders

            publisherForwards
                .filter { it.toPublisherPersonId == currentPersonId && it.status == ForwardRequestStatus.PENDING }
                .forEach { r ->
                    items += NotificationItem(
                        id = r.id,
                        category = NotificationCategory.TRANSFER_REQUEST,
                        title = "Transfer Request: ${r.personNameSnapshot}",
                        subtitle = "From ${r.fromPublisherNameSnapshot}",
                        timestamp = r.requestedAt,
                        route = Destinations.PUBLISHER_FORWARD_REQUESTS,
                    )
                }

            // "New House Holder Assignment... You have received a new
            // assignment from [Assigned By]." (spec's own exact worked
            // notification text).
            assignments
                .filter { it.toPublisherPersonId == currentPersonId && it.status == HouseholderAssignmentStatus.PENDING }
                .forEach { a ->
                    items += NotificationItem(
                        id = a.id,
                        category = NotificationCategory.TRANSFER_REQUEST,
                        title = "New House Holder Assignment: ${a.personNameSnapshot}",
                        subtitle = "From ${a.assignedByNameSnapshot} · ${a.recordType.assignmentLabel()}",
                        timestamp = a.assignedAt,
                        route = Destinations.INCOMING_HOUSEHOLDER_ASSIGNMENTS,
                    )
                }

            announcements
                .filter { it.congregationId == congregationId && it.notifiable() }
                .forEach { a ->
                    items += NotificationItem(
                        id = a.id,
                        category = NotificationCategory.ANNOUNCEMENT,
                        title = "New Announcement: ${a.title}",
                        subtitle = a.notificationPreview(),
                        timestamp = a.publishedAt ?: a.createdAt,
                        route = Destinations.PUBLISHER_ANNOUNCEMENTS,
                    )
                }

            schedules
                .filter { it.kind == ScheduleKind.CALENDAR_EVENT && it.congregationId == congregationId }
                .forEach { s ->
                    items += NotificationItem(
                        id = s.id,
                        category = NotificationCategory.CALENDAR_SCHEDULE,
                        title = "New Calendar Event: ${s.title}",
                        subtitle = formatRecordTimestamp(s.startTime),
                        timestamp = s.createdAt,
                        route = Destinations.CALENDAR,
                    )
                }

            items.sortedByDescending { it.timestamp }.take(50)
        },
    )
}

/** A Circuit Overseer announcement notifies only once published and while it is still active (not a draft, archived or expired one). */
private fun Announcement.notifiable(): Boolean = !isCircuitOverseerStyle || (status == Announcement.STATUS_PUBLISHED && lifecycle(System.currentTimeMillis()) == com.emfitsolutions.gopreach.data.model.AnnouncementLifecycle.ACTIVE)

/** What the notification may show: the original announcements show their text; a Circuit Overseer announcement never puts its content in a preview. */
private fun Announcement.notificationPreview(): String = if (isCircuitOverseerStyle) "From the Circuit Overseer. Open Announcements to read it." else details

private fun startOfDay(millis: Long, plusDays: Int = 0): Long = java.util.Calendar.getInstance().apply {
    timeInMillis = millis
    add(java.util.Calendar.DAY_OF_MONTH, plusDays)
    set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
}.timeInMillis

/** The To Do / To Continue drawings of [myGroupId] (or drawn by [personId]) dated today or tomorrow, as notification items. */
internal fun territoryWorkItems(
    drawings: List<com.emfitsolutions.gopreach.data.model.TerritoryDrawing>, personId: String, myGroupId: String?, now: Long,
): List<NotificationItem> {
    val today = startOfDay(now)
    val tomorrow = startOfDay(now, 1)
    val dateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    return drawings
        .filter { it.status != com.emfitsolutions.gopreach.data.model.DrawingStatus.FINISHED && it.statusDate > 0L }
        .filter { (myGroupId != null && it.groupId == myGroupId) || it.userId == personId }
        .mapNotNull { d ->
            val day = startOfDay(d.statusDate)
            val when_ = when (day) { today -> "today"; tomorrow -> "tomorrow"; else -> return@mapNotNull null }
            val what = d.name.takeIf { it.isNotBlank() } ?: d.territoryName.takeIf { it.isNotBlank() } ?: "a territory"
            NotificationItem(
                id = "td_" + d.id + "_" + when_ + "_" + day,
                category = NotificationCategory.CALENDAR_SCHEDULE,
                title = "Territory work " + when_ + ": " + d.status.label + " - " + what,
                subtitle = listOf(d.territoryName.takeIf { it.isNotBlank() && it != what }, d.status.dateLabel + ": " + dateFormat.format(Date(day))).filterNotNull().joinToString(" · "),
                timestamp = today,
                route = Destinations.MANAGE_TERRITORIES_BASE,
            )
        }
}