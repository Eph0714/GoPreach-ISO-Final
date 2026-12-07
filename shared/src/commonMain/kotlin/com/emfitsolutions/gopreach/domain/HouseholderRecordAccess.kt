package com.emfitsolutions.gopreach.domain

import com.emfitsolutions.gopreach.data.model.AdminRole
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
    /** The congregation of [Mode.CONGREGATION]: every assigned record of it is inside. */
    val congregationId: String? = null,
) {
    enum class Mode(val label: String) {
        OWN("My House Holder Records"),
        GROUP("FS Group House Holder Records"),
        CONGREGATION("Congregation House Holder Records"),
    }

    val isGroup: Boolean get() = mode == Mode.GROUP
    val isCongregation: Boolean get() = mode == Mode.CONGREGATION

    /** Records of more than one publisher (FS Group or Congregation): the publisher is shown and can be chosen. */
    val isShared: Boolean get() = mode != Mode.OWN

    /** The congregation the records must be in, or null for no limit (own records). */
    private val inCongregation: String? get() = if (isCongregation) congregationId else group?.congregationId

    /** Whether records assigned to [publisherPersonId] are inside this access. */
    fun allowsPublisher(publisherPersonId: String): Boolean =
        publisherPersonId.isNotBlank() && (isCongregation || publisherPersonId in publisherIds)

    /** Whether [record] may be viewed and exported here. */
    fun allows(record: InterestedPerson): Boolean =
        personId.isNotBlank() &&
            record.status == RecordStatus.ACTIVE &&
            record.pipelineStage in PipelineStage.ministry &&
            allowsPublisher(record.publisherPersonId) &&
            (inCongregation == null || record.congregationId == inCongregation)

    /**
     * Whether [record] belongs to this access by its assigned publisher alone, whatever its status: what a Ministry list
     * (including its Recycle Bin) may put into a quick export.
     */
    fun ownsRecord(record: InterestedPerson): Boolean =
        personId.isNotBlank() && allowsPublisher(record.publisherPersonId) && (inCongregation == null || record.congregationId == inCongregation)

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

        /**
         * The whole-congregation access of [personId], or null when they hold no congregation-wide role there: the Super
         * Admin, or an ACTIVE Admin, Coordinator Elder, Service Overseer or Secretary assignment in [congregationId]
         * (the same roles the server lets read every record of the congregation).
         */
        fun congregation(personId: String, congregationId: String?, assignments: List<RoleAssignment>, isSuperAdmin: Boolean = false): HouseholderRecordAccess? {
            if (personId.isBlank() || congregationId.isNullOrBlank()) return null
            val wide = isSuperAdmin || assignments.any { a ->
                a.personId == personId && a.status == RoleAssignmentStatus.ACTIVE && a.congregationId == congregationId &&
                    (a.resolvedRoleTypeOrNull() as? RoleType.Admin)?.role in CONGREGATION_WIDE_ROLES
            }
            if (!wide) return null
            return HouseholderRecordAccess(personId, Mode.CONGREGATION, officerLabel = "Congregation", congregationId = congregationId)
        }

        /** The views [personId] may choose, My House Holder Records first. */
        fun available(personId: String, congregationId: String?, groups: List<Group>, assignments: List<RoleAssignment>, isSuperAdmin: Boolean = false): List<Mode> =
            listOfNotNull(
                Mode.OWN,
                Mode.GROUP.takeIf { group(personId, congregationId, groups, assignments) != null },
                Mode.CONGREGATION.takeIf { congregation(personId, congregationId, assignments, isSuperAdmin) != null },
            )

        /** [wanted] when the person may have it; otherwise their own records only. */
        fun resolve(
            personId: String,
            wanted: Mode,
            congregationId: String?,
            groups: List<Group>,
            assignments: List<RoleAssignment>,
            isSuperAdmin: Boolean = false,
        ): HouseholderRecordAccess = when (wanted) {
            Mode.OWN -> null
            Mode.GROUP -> group(personId, congregationId, groups, assignments)
            Mode.CONGREGATION -> congregation(personId, congregationId, assignments, isSuperAdmin)
        } ?: own(personId)

        private val CONGREGATION_WIDE_ROLES = setOf(AdminRole.ADMIN_PER_CONGREGATION, AdminRole.COORDINATOR_ELDER, AdminRole.SERVICE_OVERSEER, AdminRole.SECRETARY)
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
