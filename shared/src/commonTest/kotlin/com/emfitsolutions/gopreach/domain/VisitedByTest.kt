package com.emfitsolutions.gopreach.domain

import com.emfitsolutions.gopreach.data.json.DocJson
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.Visit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The same rules as the Ministry Coordinates Tracker's cleanVisitorNames (test/visited_by_test.dart). */
class VisitedByTest {
    @Test fun namesAreTidiedAndJoined() {
        assertEquals("Ana Reyes, Ben Cruz", VisitedBy.clean("  Ana   Reyes ,Ben Cruz,, "))
        assertEquals("Ana, Ben, Carlo", VisitedBy.clean("Ana; Ben\nCarlo"))
        assertEquals(listOf("Ana", "Ben"), VisitedBy.names("Ana,Ben"))
        assertEquals("", VisitedBy.clean(null))
        assertNull(VisitedBy.stored("  , ; "))
    }

    @Test fun savingNeverInventsAndCanClear() {
        assertEquals("Ana", VisitedBy.toSave(" Ana ", null))
        assertNull(VisitedBy.toSave("", null), "left empty on a record that never had it: stays absent")
        assertEquals("", VisitedBy.toSave("", "Ana"), "removed names are saved as an empty text, so the server clears them")
        assertEquals("", VisitedBy.toSave(" ", ""))
    }

    @Test fun aVisitShowsItsTypedNamesElseTheRecordedPublisher() {
        val names = mapOf("p1" to "Ana Reyes")
        assertEquals("Ben Cruz, Ana Reyes", VisitedBy.of(Visit(publisherPersonId = "p1", visitedByNames = "Ben Cruz, Ana Reyes"), names))
        assertEquals("Ana Reyes", VisitedBy.of(Visit(publisherPersonId = "p1"), names))
        assertEquals("Ana Reyes", VisitedBy.of(Visit(publisherPersonId = "p1", visitedByNames = ""), names))
        assertNull(VisitedBy.of(Visit(publisherPersonId = "unknown"), names))
    }

    @Test fun theFieldTravelsWithTheDocumentAndOlderDocumentsStillRead() {
        val v = DocJson.decodeFromString(Visit.serializer(), """{"interestedPersonId":"r1","visitDate":5,"visitedByNames":"Ana, Ben","somethingNew":1}""")
        assertEquals("Ana, Ben", v.visitedByNames)
        assertTrue(DocJson.encodeToString(Visit.serializer(), v).contains("\"visitedByNames\":\"Ana, Ben\""))
        assertNull(DocJson.decodeFromString(Visit.serializer(), """{"interestedPersonId":"r1"}""").visitedByNames)
        // Null is left out (the server then keeps what MCT wrote), an empty text is sent (it clears).
        assertFalse(DocJson.encodeToString(Visit.serializer(), Visit()).contains("visitedByNames"))
        assertTrue(DocJson.encodeToString(Visit.serializer(), Visit(visitedByNames = "")).contains("\"visitedByNames\":\"\""))
        val p = DocJson.decodeFromString(InterestedPerson.serializer(), """{"name":"X","visitedByNames":"Ana"}""")
        assertEquals("Ana", p.visitedByNames)
        assertNull(DocJson.decodeFromString(InterestedPerson.serializer(), """{"name":"X"}""").visitedByNames)
    }
}
