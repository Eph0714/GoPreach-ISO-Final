package com.emfitsolutions.gopreach.data.location

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflinePlaceResolverNamesTest {
    @Test
    fun barangaysAreSpelledAsInThePsgcList() {
        assertEquals("Osmeña", OfflinePlaceResolver.barangayName("SOLANO|OSME A"))
        assertEquals("Ocao-Capiniaan", OfflinePlaceResolver.barangayName("ARITAO|OCAO CAPINIAAN"))
        assertEquals("Pilar D. Galima", OfflinePlaceResolver.barangayName("SOLANO|PILAR D GALIMA"))
        assertEquals("Santa Cruz", OfflinePlaceResolver.barangayName("BAGABAG|STA CRUZ"))
        assertEquals("District III", OfflinePlaceResolver.barangayName("BAYOMBONG|DISTRICT III POB"))
        assertEquals("District IV", OfflinePlaceResolver.barangayName("BAYOMBONG|DISTRICT IV"))
        assertEquals("Dupax Del Norte", OfflinePlaceResolver.display("DUPAX DEL NORTE", stripPob = false))
    }
}
