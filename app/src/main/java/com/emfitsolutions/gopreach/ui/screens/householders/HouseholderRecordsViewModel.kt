package com.emfitsolutions.gopreach.ui.screens.householders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.emfitsolutions.gopreach.data.model.Group
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.RecordStatus
import com.emfitsolutions.gopreach.data.model.RoleAssignment
import com.emfitsolutions.gopreach.data.model.Visit
import com.emfitsolutions.gopreach.data.report.HouseholderReportData
import com.emfitsolutions.gopreach.data.report.HouseholderReportEntry
import com.emfitsolutions.gopreach.data.report.HouseholderReportFormat
import com.emfitsolutions.gopreach.data.report.HvPublisherInfo
import com.emfitsolutions.gopreach.data.report.hvPublisherInfo
import com.emfitsolutions.gopreach.data.report.StatusCounts
import com.emfitsolutions.gopreach.data.report.TerritoryPlace
import com.emfitsolutions.gopreach.data.report.territoryPlaces
import com.emfitsolutions.gopreach.data.repository.TerritoryAssignmentRepository
import com.emfitsolutions.gopreach.data.report.auditDescription
import com.emfitsolutions.gopreach.data.report.householderEntries
import com.emfitsolutions.gopreach.data.repository.AuditLogRepository
import com.emfitsolutions.gopreach.data.repository.CongregationRepository
import com.emfitsolutions.gopreach.data.repository.GroupRepository
import com.emfitsolutions.gopreach.data.repository.InterestedPersonRepository
import com.emfitsolutions.gopreach.data.repository.PersonRepository
import com.emfitsolutions.gopreach.data.repository.RoleAssignmentRepository
import com.emfitsolutions.gopreach.data.repository.VisitRepository
import com.emfitsolutions.gopreach.domain.HouseholderRecordAccess
import com.emfitsolutions.gopreach.domain.fsGroupMemberIds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale

/** One assigned publisher's line in the Group Householder Records summary table. */
data class PublisherSummaryRow(val publisherId: String, val name: String, val counts: StatusCounts, val visitCount: Int)

/**
 * What the Householder Records pages and every Householder Records export may show to the signed-in person, and nothing
 * more: [entries] are only the records [access] allows (with their visits), [names] only the people those rows mention.
 */
data class HouseholderRecordsState(
    val access: HouseholderRecordAccess,
    val entries: List<HouseholderReportEntry> = emptyList(),
    val names: Map<String, String> = emptyMap(),
    val generatedBy: String = "",
    val congregationName: String? = null,
    val groupName: String? = null,
    /** Group mode: every member of the FS Group (members without records show zeros). Own mode: the person alone. */
    val publishers: List<PublisherSummaryRow> = emptyList(),
    /** The FS Group's assigned territory (the officer's group, or the publisher's own): the default places of the filters. */
    val assigned: List<TerritoryPlace> = emptyList(),
    val loaded: Boolean = false,
    /** The FS Group whose territory is the default of the place filters. */
    val ownGroupId: String? = null,
    val ownCongregationId: String? = null,
    /** personId -> Status and Congregation Role of the publishers these records belong to (and the viewer). */
    val publisherInfo: Map<String, HvPublisherInfo> = emptyMap(),
    /** The views this person may choose: My, FS Group (an officer), Congregation (a congregation-wide role). */
    val available: List<HouseholderRecordAccess.Mode> = listOf(HouseholderRecordAccess.Mode.OWN),
) {
    val counts: StatusCounts by lazy { StatusCounts.of(entries.map { it.person }) }
    val visitCount: Int get() = entries.sumOf { it.visitCount }
    val authorizedIds: Set<String> by lazy { entries.mapTo(HashSet()) { it.person.id } }
}

/**
 * Backs "My Householder Records", "Group Householder Records" and the Householder Records export. Every list it hands
 * out goes through [HouseholderRecordAccess] first (a publisher: own records; an FS Group officer: own and their one
 * FS Group's members'), worked out again from the live role assignments each time they change. It only reads: nothing
 * here saves or changes a householder or a visit, except the local audit entry written for each export.
 */
class HouseholderRecordsViewModel(
    private val interestedPersonRepository: InterestedPersonRepository,
    private val visitRepository: VisitRepository,
    private val groupRepository: GroupRepository,
    private val roleAssignmentRepository: RoleAssignmentRepository,
    private val personRepository: PersonRepository,
    private val congregationRepository: CongregationRepository,
    private val auditLogRepository: AuditLogRepository,
    private val territoryAssignmentRepository: TerritoryAssignmentRepository,
) : ViewModel() {

    /** Keeps the visits on this device current while a Householder Records page is open. Offline, the saved ones are used. */
    fun startVisitSync(): Flow<Unit> = visitRepository.startRemoteSyncAllForCongregationView()

    /** Only the access rule (no records): light enough for a Ministry list deciding what its exports may include. */
    fun access(personId: String, wanted: HouseholderRecordAccess.Mode, congregationId: String?): Flow<HouseholderRecordAccess> =
        combine(groupRepository.observeAll(), roleAssignmentRepository.observeAll()) { groups, assignments ->
            HouseholderRecordAccess.resolve(personId, wanted, congregationId, groups, assignments)
        }

    private data class Base(
        val records: List<InterestedPerson>,
        val groups: List<Group>,
        val assignments: List<RoleAssignment>,
        val people: Map<String, String>,
        val congregations: Map<String, String>,
        val superAdmins: Set<String>,
    )

    /** The authorized records of [personId] in [wanted] mode (falls back to their own records when they are not an officer). */
    fun state(personId: String, wanted: HouseholderRecordAccess.Mode, congregationId: String?): Flow<HouseholderRecordsState> {
        val base = combine(
            interestedPersonRepository.observeAll(),
            groupRepository.observeAll(),
            roleAssignmentRepository.observeAll(),
            personRepository.observeAll().map { list -> list.associate { it.id to it.fullName.trim() } to list.filter { it.isSuperAdmin }.mapTo(HashSet()) { it.id } },
            congregationRepository.observeAll().map { list -> list.associate { it.id to it.name } },
        ) { records, groups, assignments, (people, superAdmins), congregations -> Base(records, groups, assignments, people, congregations, superAdmins) }
        val territory = combine(territoryAssignmentRepository.observeAssignments(), territoryAssignmentRepository.observeBarangayClaims()) { a, c -> a to c }
        return combine(base, visitRepository.observeAllVisits(), territory) { b, visits, (assignments, claims) ->
            val state = build(personId, wanted, congregationId, b, visits)
            val groupIds = setOfNotNull(state.access.group?.id ?: state.ownGroupId)
            state.copy(assigned = territoryPlaces(groupIds, assignments.filter { it.congregationId == state.ownCongregationId || state.ownCongregationId == null }, claims))
        }
    }

    private fun build(personId: String, wanted: HouseholderRecordAccess.Mode, congregationId: String?, b: Base, visits: List<Visit>): HouseholderRecordsState {
        val superAdmin = personId in b.superAdmins
        val access = HouseholderRecordAccess.resolve(personId, wanted, congregationId, b.groups, b.assignments, superAdmin)
        val allowed = access.filter(b.records)
        val ids = allowed.mapTo(HashSet()) { it.id }
        val visitsByPerson = visits.filter { it.interestedPersonId in ids }.distinctBy { it.interestedPersonId to it.id }.groupBy { it.interestedPersonId }

        // Only the names these rows mention: assigned publishers, visitors, whoever logged a visit, the group's members, the viewer.
        val mentioned = buildSet {
            add(personId)
            addAll(access.publisherIds)
            allowed.forEach { add(it.publisherPersonId) }
            visitsByPerson.values.flatten().forEach { add(it.publisherPersonId); add(it.createdByPersonId) }
        }.filter { it.isNotBlank() }
        val names = mentioned.mapNotNull { id -> b.people[id]?.takeIf { it.isNotBlank() }?.let { id to it } }.toMap()
        val entries = householderEntries(allowed, visitsByPerson, names)

        val ownGroup = access.group ?: b.groups.firstOrNull { g ->
            g.status == RecordStatus.ACTIVE && (congregationId.isNullOrBlank() || g.congregationId == congregationId) && personId in fsGroupMemberIds(g, b.assignments)
        }
        val congregation = (access.group?.congregationId ?: access.congregationId ?: congregationId)?.let { b.congregations[it] }

        val byPublisher = entries.groupBy { it.publisherId }
        // FS Group: every member (zeros for those without records). Congregation: the publishers who have records.
        val publisherIds = when (access.mode) {
            HouseholderRecordAccess.Mode.OWN -> setOf(personId)
            HouseholderRecordAccess.Mode.GROUP -> access.publisherIds
            HouseholderRecordAccess.Mode.CONGREGATION -> byPublisher.keys.filter { it.isNotBlank() }.toSet()
        }
        val publishers = publisherIds.map { id ->
            val list = byPublisher[id].orEmpty()
            PublisherSummaryRow(id, names[id] ?: list.firstOrNull()?.assignedPublisher ?: "—", StatusCounts.of(list.map { it.person }), list.sumOf { it.visitCount })
        }.sortedBy { it.name.lowercase(Locale.ROOT) }

        return HouseholderRecordsState(
            access = access,
            entries = entries,
            names = names,
            generatedBy = names[personId].orEmpty(),
            congregationName = congregation,
            groupName = ownGroup?.name,
            publishers = publishers,
            loaded = true,
            ownGroupId = ownGroup?.id,
            ownCongregationId = ownGroup?.congregationId ?: congregationId,
            publisherInfo = (publisherIds + personId + byPublisher.keys).filter { it.isNotBlank() }
                .associateWith { hvPublisherInfo(it, b.assignments, b.groups) },
            available = HouseholderRecordAccess.available(personId, congregationId, b.groups, b.assignments, superAdmin),
        )
    }

    /** Records an export in the existing audit log (on this device): what kind and how many, never names or places. */
    fun logExport(state: HouseholderRecordsState, data: HouseholderReportData, format: HouseholderReportFormat, destination: String) {
        val actor = state.access.personId
        if (actor.isBlank()) return
        viewModelScope.launch {
            runCatching {
                auditLogRepository.log(
                    actorPersonId = actor,
                    action = "EXPORT_HOUSEHOLDER_RECORDS",
                    targetType = when (state.access.mode) {
                        HouseholderRecordAccess.Mode.OWN -> "MyHouseholderRecords"
                        HouseholderRecordAccess.Mode.GROUP -> "GroupHouseholderRecords"
                        HouseholderRecordAccess.Mode.CONGREGATION -> "CongregationHouseholderRecords"
                    },
                    targetId = state.access.group?.id ?: state.access.congregationId,
                    congregationId = state.access.group?.congregationId ?: state.access.congregationId,
                    details = auditDescription(data, format, destination),
                )
            }
        }
    }
}
