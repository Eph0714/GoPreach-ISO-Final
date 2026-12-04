package com.emfitsolutions.gopreach.ui.screens.pipeline

/** One-shot hand-off from the dashboard's Recently Visited: the record Publisher Assignment should open straight away. */
object PublisherAssignmentPreset {
    private var personId: String? = null

    fun set(id: String?) { personId = id }

    fun take(): String? = personId.also { personId = null }
}

/**
 * Where a Ministry record opens: Searching, Return Visit and Bible Study their own record page; an Unassigned House Holder, Publisher
 * Assignment with that record already selected.
 */
fun ministryRecordRoute(stage: com.emfitsolutions.gopreach.data.model.PipelineStage, recordId: String): String = when (stage) {
    com.emfitsolutions.gopreach.data.model.PipelineStage.BIBLE_STUDY -> com.emfitsolutions.gopreach.ui.navigation.Destinations.bibleStudyPerson(recordId)
    com.emfitsolutions.gopreach.data.model.PipelineStage.RETURN_VISIT -> com.emfitsolutions.gopreach.ui.navigation.Destinations.returnVisitPerson(recordId)
    com.emfitsolutions.gopreach.data.model.PipelineStage.SEARCHING -> com.emfitsolutions.gopreach.ui.navigation.Destinations.searchingPerson(recordId)
    com.emfitsolutions.gopreach.data.model.PipelineStage.UNASSIGNED_HH -> {
        PublisherAssignmentPreset.set(recordId)
        com.emfitsolutions.gopreach.ui.navigation.Destinations.PUBLISHER_ASSIGNMENT
    }
}
