package com.emfitsolutions.gopreach.domain

import com.emfitsolutions.gopreach.data.model.Group
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.PublisherCategory
import com.emfitsolutions.gopreach.data.model.RecordStatus
import com.emfitsolutions.gopreach.data.model.RoleAssignment
import com.emfitsolutions.gopreach.data.model.RoleAssignmentStatus
import com.emfitsolutions.gopreach.data.model.RoleType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HouseholderRecordAccessTest {
    private val g1 = Group(id = "g1", congregationId = "solano", name = "Group 1", overseerPersonId = "go", servantPersonId = "gs", assistantPersonId = "ga")
    private val g2 = Group(id = "g2", congregationId = "solano", name = "Group 2", overseerPersonId = "go2")
    private val other = Group(id = "x1", congregationId = "bayombong", name = "Group 1", overseerPersonId = "gox")

    private fun pub(person: String, group: String?, category: PublisherCategory = PublisherCategory.REGULAR_PUBLISHER, active: Boolean = true) = RoleAssignment(
        id = "ra-$person-$group", personId = person, roleType = RoleType.serialize(RoleType.Publisher(category)), congregationId = "solano", groupId = group,
        status = if (active) RoleAssignmentStatus.ACTIVE else RoleAssignmentStatus.INACTIVE,
    )

    private val assignments = listOf(pub("ana", "g1"), pub("ben", "g1"), pub("cara", "g2"), pub("dan", "g1", PublisherCategory.REMOVED_PUBLISHER), pub("eve", "g1", active = false))

    private fun record(id: String, owner: String, congregation: String = "solano", stage: PipelineStage = PipelineStage.SEARCHING, status: RecordStatus = RecordStatus.ACTIVE) =
        InterestedPerson(id = id, name = id, publisherPersonId = owner, congregationId = congregation, pipelineStage = stage, status = status)

    @Test
    fun aPublisherSeesOnlyTheRecordsAssignedToThem() {
        val access = HouseholderRecordAccess.own("ana")
        assertTrue(access.allows(record("r1", "ana")))
        assertFalse(access.allows(record("r2", "ben")), "another publisher of the same FS Group")
        assertFalse(access.allows(record("r3", "cara")))
        assertTrue(access.allows(record("r4", "ana", stage = PipelineStage.BIBLE_STUDY)))
    }

    @Test
    fun anOfficerSeesTheirOwnGroupOnly() {
        for (officer in listOf("go", "gs", "ga")) {
            val access = assertNotNull(HouseholderRecordAccess.group(officer, "solano", listOf(g1, g2, other), assignments))
            assertEquals("g1", access.group?.id)
            assertTrue(access.allows(record("own", officer)), "the officer's own records")
            assertTrue(access.allows(record("a", "ana")))
            assertTrue(access.allows(record("b", "ben")))
            assertFalse(access.allows(record("c", "cara")), "another FS Group")
            assertFalse(access.allows(record("x", "ana", congregation = "bayombong")), "another congregation")
        }
        assertEquals("Group Servant", HouseholderRecordAccess.group("gs", "solano", listOf(g1), assignments)?.officerLabel)
    }

    @Test
    fun removedAndInactivePublishersAreNotMembers() {
        val access = assertNotNull(HouseholderRecordAccess.group("go", "solano", listOf(g1), assignments))
        assertFalse(access.allows(record("d", "dan")))
        assertFalse(access.allows(record("e", "eve")))
    }

    @Test
    fun aPublisherWithoutAnOfficerSlotHasNoGroupAccess() {
        assertNull(HouseholderRecordAccess.group("ana", "solano", listOf(g1, g2), assignments))
        val resolved = HouseholderRecordAccess.resolve("ana", HouseholderRecordAccess.Mode.GROUP, "solano", listOf(g1, g2), assignments)
        assertEquals(HouseholderRecordAccess.Mode.OWN, resolved.mode)
        assertFalse(resolved.allows(record("b", "ben")))
        assertNull(HouseholderRecordAccess.group("gox", "solano", listOf(other), assignments), "an officer of a group in another congregation")
        assertNull(HouseholderRecordAccess.group("go", "solano", listOf(g1.copy(status = RecordStatus.INACTIVE)), assignments), "an inactive group")
    }

    @Test
    fun accessFollowsAPublisherWhoTransfersToAnotherGroup() {
        val moved = assignments.map { if (it.personId == "ben") it.copy(groupId = "g2") else it }
        val before = assertNotNull(HouseholderRecordAccess.group("go", "solano", listOf(g1, g2), assignments))
        val after = assertNotNull(HouseholderRecordAccess.group("go", "solano", listOf(g1, g2), moved))
        val newGroup = assertNotNull(HouseholderRecordAccess.group("go2", "solano", listOf(g1, g2), moved))
        assertTrue(before.allows(record("b", "ben")))
        assertFalse(after.allows(record("b", "ben")))
        assertTrue(newGroup.allows(record("b", "ben")))
    }

    @Test
    fun quickExportsFollowTheAssignedPublisherIncludingRecycleBinRecords() {
        val publisher = HouseholderRecordAccess.own("ana")
        assertTrue(publisher.ownsRecord(record("bin", "ana", status = RecordStatus.INACTIVE)))
        assertFalse(publisher.ownsRecord(record("b", "ben")))
        val officer = assertNotNull(HouseholderRecordAccess.group("go", "solano", listOf(g1, g2), assignments))
        assertTrue(officer.ownsRecord(record("b", "ben", status = RecordStatus.INACTIVE)))
        assertFalse(officer.ownsRecord(record("c", "cara")))
        assertFalse(officer.ownsRecord(record("x", "ana", congregation = "bayombong")))
        assertFalse(HouseholderRecordAccess.own("").ownsRecord(record("u", "")))
    }

    @Test
    fun unassignedRecycledAndUnassignedHouseholdersAreNeverIncluded() {
        val access = assertNotNull(HouseholderRecordAccess.group("go", "solano", listOf(g1), assignments))
        assertFalse(access.allows(record("u", "")))
        assertFalse(access.allows(record("bin", "ana", status = RecordStatus.INACTIVE)))
        assertFalse(access.allows(record("uhh", "ana", stage = PipelineStage.UNASSIGNED_HH)))
        assertEquals(listOf("a"), access.filter(listOf(record("a", "ana"), record("a", "ana"), record("c", "cara"))).map { it.id })
    }
}
