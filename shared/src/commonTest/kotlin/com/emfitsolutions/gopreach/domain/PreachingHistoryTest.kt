package com.emfitsolutions.gopreach.domain

import com.emfitsolutions.gopreach.data.model.CreditHourRecord
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.ManualMinistryCount
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.PlannerDay
import com.emfitsolutions.gopreach.data.model.PreachingActivity
import com.emfitsolutions.gopreach.data.model.Visit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PreachingHistoryTest {
    private val tz = TimeZone.currentSystemDefault()
    private fun day(d: Int, m: Int = 12) = LocalDate(2026, m, d).atStartOfDayIn(tz).toEpochMilliseconds()
    private val december = MonthBounds.of(day(1))
    private val me = "pub1"

    @Test fun timeIsShownExactlyAsRecorded() {
        assertEquals("3h", formatDuration(180))
        assertEquals("2h 30 min", formatDuration(150))
        assertEquals("30 min", formatDuration(30))
        assertEquals("1h 45 min", formatDuration(105))
        assertEquals("5h 15 min", formatDuration(315))
        assertEquals("30h", formatDuration(1800))
        assertEquals("0h", formatDuration(0))
        assertEquals("15h 28 min", formatHourFigure(15 + 28 / 60.0))
    }

    @Test fun theFormFollowsTheSameRulesAsMct() {
        fun v(pioneer: Boolean, minutes: Int = 0, credit: Int = 0, cat: String? = null, yes: Boolean = true, remarks: String = "", dayStart: Long = day(10), others: Int = 0) =
            PreachingActivityRules.validate(pioneer, dayStart, day(10), minutes, credit, cat, yes, remarks, 0, others)
        assertNull(v(pioneer = true, minutes = 150))
        assertEquals("A future date cannot be recorded.", v(pioneer = true, minutes = 60, dayStart = day(11)))
        assertEquals("Choose the credit hours activity.", v(pioneer = true, credit = 60))
        assertNull(v(pioneer = true, credit = 60, cat = "default_ldc"))
        assertTrue(v(pioneer = true)!!.startsWith("Enter the preaching time"))
        assertNull(v(pioneer = true, remarks = "Cart witnessing"))
        assertNull(v(pioneer = false, yes = true))
        assertTrue(v(pioneer = false, yes = false)!!.startsWith("Choose Yes"))
        assertEquals("A day cannot have more than 24 hours.", v(pioneer = true, minutes = 120, others = 23 * 60))
        // A non-Pioneer's time is never counted, so it cannot go over the day either.
        assertNull(v(pioneer = false, minutes = 5000))
    }

    @Test fun oneRecordPerDateWithItsEntries() {
        val a1 = PreachingActivity(id = "a1", publisherPersonId = me, dayStart = day(10), minutes = 90, createdAt = 1)
        val a2 = PreachingActivity(id = "a2", publisherPersonId = me, dayStart = day(10), minutes = 60, creditMinutes = 30, creditRecordId = "c1", createdAt = 2)
        val binned = PreachingActivity(id = "a3", publisherPersonId = me, dayStart = day(10), minutes = 600, status = PreachingActivity.STATUS_DELETED)
        // My Planner holds the activities' 150 minutes plus 20 minutes of the timer.
        val planner = listOf(PlannerDay(id = "p10", publisherPersonId = me, dayStart = day(10), totalMinutes = 170))
        val credits = listOf(
            CreditHourRecord(id = "c1", publisherPersonId = me, dayStart = day(10), minutes = 30),
            CreditHourRecord(id = "c2", publisherPersonId = me, dayStart = day(4), hours = 2),
        )
        val days = PreachingHistory.days(me, december, listOf(a2, binned, a1), planner, credits, emptyList(), emptyList(), emptyList())
        assertEquals(listOf(day(10), day(4)), days.map { it.dayStart }) // newest first
        val tenth = days.first()
        assertEquals(listOf(HistoryPartSource.ACTIVITY, HistoryPartSource.ACTIVITY, HistoryPartSource.PLANNER_TIME), tenth.parts.map { it.source }.sortedBy { it.ordinal })
        assertEquals(170, tenth.preachingMinutes)
        assertEquals(30, tenth.creditMinutes)
        assertEquals("3h 20 min", formatDuration(tenth.totalMinutes))
        assertEquals(120, days[1].creditMinutes) // c2 belongs to no activity
        val sum = PreachingHistory.summary(me, december, days, emptyList(), emptyList(), emptyList())
        assertEquals(170, sum.preachingMinutes)
        assertEquals(150, sum.creditMinutes)
        assertEquals(2, sum.days)
    }

    @Test fun bibleStudiesCountOncePerMonthByTheStageOfTheVisit() {
        val ana = InterestedPerson(id = "ana", publisherPersonId = me, name = "Ana", pipelineStage = PipelineStage.RETURN_VISIT)
        val ben = InterestedPerson(id = "ben", publisherPersonId = me, name = "Ben", pipelineStage = PipelineStage.BIBLE_STUDY)
        val visits = listOf(
            // Ana was a Bible Study in December and became a Return Visit later: December keeps her.
            Visit(id = "v1", interestedPersonId = "ana", publisherPersonId = me, visitDate = day(3) + 3_600_000, stageAtVisit = PipelineStage.BIBLE_STUDY),
            Visit(id = "v2", interestedPersonId = "ana", publisherPersonId = me, visitDate = day(9) + 3_600_000, stageAtVisit = PipelineStage.BIBLE_STUDY),
            // An older visit without a stage counts under the current one.
            Visit(id = "v3", interestedPersonId = "ben", publisherPersonId = me, visitDate = day(9) + 7_200_000),
        )
        val days = PreachingHistory.days(me, december, emptyList(), emptyList(), emptyList(), emptyList(), listOf(ana, ben), visits)
        assertEquals(listOf("Ana", "Ben"), days.first { it.dayStart == day(9) }.studyNames)
        assertEquals(1, days.first { it.dayStart == day(3) }.bibleStudies)
        val typed = listOf(ManualMinistryCount(id = "m1", publisherPersonId = me, dayStart = day(5), stage = "BIBLE_STUDY", quantity = 1))
        val sum = PreachingHistory.summary(me, december, days, listOf(ana, ben), visits, typed)
        assertEquals(3, sum.bibleStudies) // Ana once (two sessions), Ben, and one typed
    }

    @Test fun aNonPioneerTookPartWhenAnActivitySaysYes() {
        val yes = PreachingActivity(id = "y", publisherPersonId = me, dayStart = day(2), participated = true)
        val days = PreachingHistory.days(me, december, listOf(yes), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        assertTrue(days.single().participated)
        val no = PreachingActivity(id = "n", publisherPersonId = me, dayStart = day(2), participated = false, remarks = "Sick")
        assertFalse(PreachingHistory.days(me, december, listOf(no), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()).single().participated)
    }

    @Test fun anotherPublishersRecordsAreNeverShown() {
        val theirs = PreachingActivity(id = "x", publisherPersonId = "pub2", dayStart = day(2), minutes = 60)
        val planner = listOf(PlannerDay(id = "p", publisherPersonId = "pub2", dayStart = day(2), totalMinutes = 60))
        assertTrue(PreachingHistory.days(me, december, listOf(theirs), planner, emptyList(), emptyList(), emptyList(), emptyList()).isEmpty())
    }
}
