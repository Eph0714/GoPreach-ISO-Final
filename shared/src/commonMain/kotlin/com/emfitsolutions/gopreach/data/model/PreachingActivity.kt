package com.emfitsolutions.gopreach.data.model

import com.emfitsolutions.gopreach.platform.DocumentId

/**
 * "Field Service Report and Preaching Activity Management" spec — one preaching activity a publisher recorded
 * (several a day are allowed; Preaching History shows them as one daily record). Recorded here or in Ministry
 * Coordinates Tracker (MCT): both apps read and write the same records, so an activity is recorded once and
 * managed from either.
 *
 * An activity's time is also added to the day's [PlannerDay.totalMinutes] and its credit hours are kept as a
 * [CreditHourRecord] ([creditRecordId]) — so My Planner and the Monthly Report count them exactly as they count
 * anything else, and editing or deleting changes them by exactly the difference (nothing is counted twice).
 *
 * Bible Studies are never typed: each Bible Study conducted is a [Visit] on the householder's record
 * ([studyRecords]), and the month counts every Bible Study record visited once.
 *
 * Deleting moves the record to the Recycle Bin ([status] = [STATUS_DELETED]): its time and credit hours stop
 * counting, and either app can restore it (it comes back under the same id) or remove it for good.
 *
 * Every field MCT writes is listed here: this app drops unknown fields when it saves a record again.
 *
 * Backend collection: `preachingActivities/{id}` (owner-only).
 */
@kotlinx.serialization.Serializable
data class PreachingActivity(
    @field:DocumentId val id: String = "",
    val publisherPersonId: String = "",
    /** Start-of-day millis of the date it was done (see [com.emfitsolutions.gopreach.domain.DayBounds]). */
    val dayStart: Long = 0L,
    /** The publisher's category for the month when it was saved (e.g. REGULAR_PIONEER). */
    val category: String? = null,
    /** Preaching time in exact minutes (Pioneers). Never rounded. */
    val minutes: Int = 0,
    /** Credit hours in exact minutes (Pioneers, only when "Include Credit Hours" was used). */
    val creditMinutes: Int = 0,
    val creditCategoryId: String? = null,
    val creditNote: String? = null,
    /** The [CreditHourRecord] that holds [creditMinutes]. */
    val creditRecordId: String? = null,
    /** A [ManualMinistryCount] (typed Bible Studies of My Planner) this activity took over, kept equal to it. */
    val studyCountId: String? = null,
    /** Bible Studies of this activity: [typedStudies] + [studyRecords]. */
    val bibleStudies: Int = 0,
    val typedStudies: Int = 0,
    /** The Bible Study records conducted that day; null on activities saved before records were chosen. */
    val studyRecords: List<StudyRecordLink>? = null,
    /** Participated in preaching (non-Pioneers; for a Pioneer, true when it has preaching time). */
    val participated: Boolean = true,
    val remarks: String? = null,
    /** Which app recorded it ("MCT" or "GoPreach"). */
    val source: String? = null,
    /** A GoPreach line (My Planner time, a credit-hour record, typed Bible Studies) moved to the Recycle Bin. */
    val origin: String? = null,
    /** null while counted; [STATUS_DELETED] in the Recycle Bin. */
    val status: String? = null,
    val deletedAt: Long? = null,
    val deletedByPersonId: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val isDeleted: Boolean get() = status == STATUS_DELETED

    /** The Bible Study records it conducted (none for an older activity). */
    val links: List<StudyRecordLink> get() = studyRecords.orEmpty()

    /** Time it adds to the day: preaching plus credit. */
    val totalMinutes: Int get() = minutes + creditMinutes

    companion object {
        const val STATUS_DELETED = "DELETED"
        const val SOURCE_GOPREACH = "GoPreach"
    }
}

/** One Bible Study record an activity conducted: the householder record, the visit made for it, and its name. */
@kotlinx.serialization.Serializable
data class StudyRecordLink(
    val recordId: String = "",
    val visitId: String? = null,
    val name: String = "",
)
