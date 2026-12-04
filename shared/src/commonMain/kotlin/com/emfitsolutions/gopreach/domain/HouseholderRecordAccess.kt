package com.emfitsolutions.gopreach.domain

import com.emfitsolutions.gopreach.data.model.Group
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.PublisherCategory
import com.emfitsolutions.gopreach.data.model.RecordStatus
import com.emfitsolutions.gopreach.data.model.RoleAssignment
import com.emfitsolutions.gopreach.data.model.RoleAssignmentStatus
import com.emfitsolutions.gopreach.data.model.RoleType

/**
 * Which Householder Records (Searching, Return Visit and Bible Study) a person may view and export in the Householder
 * Records modules ("My Householder Records" / "Group Householder Records") and in every Householder Records export:
 *
 *  - [Mode.OWN] — a publisher, and anyone looking at their own list: only the records assigned under their own name.
 *  - [Mode.GROUP] — the Group Overseer, Group Servant or Group Assistant of an FS Group (read from the group's own three
 *    slots, never from a profile field): their own records and the records assigned to the members of that one group, in
 *    that group's congregation. A person who holds none of the three slots gets no group access at all.
 *
 * Membership is worked out from the live role assignments every time, so it follows a publisher who is moved to another
 * FS Group at once (the old group's officers lose their records, the new group's officers gain them). Viewing or
 * exporting never grants anything else: this decides what may be read, nothing about editing or deleting.
 *
 * Only ACTIVE records are included (the Recycle Bin stays out), and never an Unassigned House Holder or a record without
 * an assigned publisher.
 */
data class HouseholderRecordAccess(
    val personId: String,
    val mode: Mode,
    /** The officer's FS Group in [Mode.GROUP]; null in [Mode.OWN]. */
    val group: Group? = null,
    /** "Group Overseer", "Group Servant" or "Group Assistant" in [Mode.GROUP]. */
    val officerLabel: String? = null,
    /** Whose records are inside: only [personId] in [Mode.OWN]; the group's members (the officer included) in [Mode.GROUP]. */
    val publisherIds: Set<String> = setOf(personId),
) {
    enum class Mode { OWN, GROUP }

    val isGroup: Boolean get() = mode == Mode.GROUP

    /** Whether records assigned to [publisherPersonId] are inside this access. */
    fun allowsPublisher(publisherPersonId: String): Boolean = publisherPersonId.isNotBlank() && publisherPersonId in publisherIds

    /** Whether [record] may be viewed and exported here. */
    fun allows(record: InterestedPerson): Boolean =
        personId.isNotBlank() &&
            record.status == RecordStatus.ACTIVE &&
            record.pipelineStage in PipelineStage.ministry &&
            allowsPublisher(record.publisherPersonId) &&
            (group == null || record.congregationId == group.congregationId)

    /**
     * Whether [record] belongs to this access by its assigned publisher alone, whatever its status: what a Ministry list
     * (including its Recycle Bin) may put into a quick export.
     */
    fun ownsRecord(record: InterestedPerson): Boolean =
        personId.isNotBlank() && allowsPublisher(record.publisherPersonId) && (group == null || record.congregationId == group.congregationId)

    /** Every record of [records] this access allows, each once. */
    fun filter(records: Iterable<InterestedPerson>): List<InterestedPerson> = records.filter(::allows).distinctBy { it.id }

    companion object {
        /** Only the person's own records. */
        fun own(personId: String): HouseholderRecordAccess = HouseholderRecordAccess(personId, Mode.OWN)

        /**
         * The FS Group access of [personId], or null when they are not the Overseer, Servant or Assistant of an active group
         * (in [congregationId] when it is given).
         */
        fun group(personId: String, congregationId: String?, groups: List<Group>, assignments: List<RoleAssignment>): HouseholderRecordAccess? {
            if (personId.isBlank()) return null
            val group = groups.firstOrNull { g ->
                g.status == RecordStatus.ACTIVE &&
                    (congregationId.isNullOrBlank() || g.congregationId == congregationId) &&
                    personId in listOfNotNull(g.overseerPersonId, g.servantPersonId, g.assistantPersonId)
            } ?: return null
            val label = when (personId) {
                group.overseerPersonId -> "Group Overseer"
                group.servantPersonId -> "Group Servant"
                else -> "Group Assistant"
            }
            return HouseholderRecordAccess(personId, Mode.GROUP, group, label, fsGroupMemberIds(group, assignments) + personId)
        }

        /** [Mode.GROUP] when [wanted] and the person is an officer; otherwise their own records only. */
        fun resolve(personId: String, wanted: Mode, congregationId: String?, groups: List<Group>, assignments: List<RoleAssignment>): HouseholderRecordAccess =
            (if (wanted == Mode.GROUP) group(personId, congregationId, groups, assignments) else null) ?: own(personId)
    }
}

/**
 * The members of [group] right now: its three officers, and every person with an ACTIVE publisher role naming the group
 * (a removed publisher is not a member). The same rule the FS Group officer modules use.
 */
fun fsGroupMemberIds(group: Group, assignments: List<RoleAssignment>): Set<String> = buildSet {
    listOfNotNull(group.overseerPersonId, group.servantPersonId, group.assistantPersonId).filter { it.isNotBlank() }.forEach(::add)
    assignments.forEach { a ->
        if (a.groupId != group.id || a.status != RoleAssignmentStatus.ACTIVE || a.personId.isBlank()) return@forEach
        val type = a.resolvedRoleTypeOrNull() as? RoleType.Publisher ?: return@forEach
        if (type.category != PublisherCategory.REMOVED_PUBLISHER) add(a.personId)
    }
}
