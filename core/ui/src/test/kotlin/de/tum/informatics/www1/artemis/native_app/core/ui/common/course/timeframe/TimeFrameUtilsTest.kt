package de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.TimeFrameUtils.defaultExpandedTimeFrames
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.TimeFrameUtils.groupByWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Instant

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class TimeFrameUtilsTest {

    @Test
    fun `test GIVEN many current and dueSoon TimeFrames WHEN calling defaultExpandedTimeFrames THEN only return current and dueSoon`() {
        val timeFrames = listOf(
            TimeFrame.Current(items(5)),
            TimeFrame.DueSoon(items(5)),
            TimeFrame.Past(items(5))
        )

        val result = defaultExpandedTimeFrames(timeFrames)

        assertEquals(2, result.size)
        assertTrue(result.contains(TimeFrame.Current::class.java))
        assertTrue(result.contains(TimeFrame.DueSoon::class.java))
    }

    @Test
    fun `test GIVEN few current and dueSoon but many future WHEN calling defaultExpandedTimeFrames THEN also future is open`() {
        val timeFrames = listOf(
            TimeFrame.Current(items(2)),
            TimeFrame.Future(items(13)),
            TimeFrame.Past(items(5))
        )

        val result = defaultExpandedTimeFrames(timeFrames)

        assertEquals(3, result.size)
        assertTrue(result.contains(TimeFrame.Current::class.java))
        assertTrue(result.contains(TimeFrame.DueSoon::class.java))
        assertTrue(result.contains(TimeFrame.Future::class.java))
    }

    @Test
    fun `test GIVEN few current, dueSoon, and future TimeFrames WHEN calling defaultExpandedTimeFrames THEN also past is open`() {
        val timeFrames = listOf(
            TimeFrame.Current(items(2)),
            TimeFrame.DueSoon(items(2)),
            TimeFrame.Future(items(2)),
            TimeFrame.Past(items(5))
        )

        val result = defaultExpandedTimeFrames(timeFrames)

        assertEquals(4, result.size)
        assertTrue(result.contains(TimeFrame.Current::class.java))
        assertTrue(result.contains(TimeFrame.DueSoon::class.java))
        assertTrue(result.contains(TimeFrame.Future::class.java))
        assertTrue(result.contains(TimeFrame.Past::class.java))
    }

    @Test
    fun `test GIVEN only noDate entries WHEN calling defaultExpandedTimeFrames THEN return noDate`() {
        val timeFrames = listOf(
            TimeFrame.NoDate(items(5))
        )

        val result = defaultExpandedTimeFrames(timeFrames)
        assertTrue(result.contains(TimeFrame.NoDate::class.java))
    }

    @Test
    fun `test GIVEN many past TimeFrames WHEN calling defaultExpandedTimeFrames THEN noDate stays closed`() {
        val timeFrames = listOf(
            TimeFrame.Past(items(7)),
            TimeFrame.NoDate(items(1))
        )

        val result = defaultExpandedTimeFrames(timeFrames)

        assertTrue(result.contains(TimeFrame.Past::class.java))
        assertFalse(result.contains(TimeFrame.NoDate::class.java))
    }

    @Test
    fun `test GIVEN few past TimeFrames but many future WHEN calling defaultExpandedTimeFrames THEN noDate opens by the past count`() {
        val timeFrames = listOf(
            TimeFrame.Future(items(4)),
            TimeFrame.Past(items(1)),
            TimeFrame.NoDate(items(1))
        )

        val result = defaultExpandedTimeFrames(timeFrames)

        assertTrue(result.contains(TimeFrame.NoDate::class.java))
    }

    @Test
    fun `test GIVEN due dates around new year WHEN grouping by week THEN the year is the one of the week`() {
        val groups = groupByWeek(
            listOf(
                TextExercise(id = 1, dueDate = Instant.parse("2027-01-02T12:00:00Z")),
                TextExercise(id = 2, dueDate = Instant.parse("2026-12-30T12:00:00Z")),
                TextExercise(id = 3, dueDate = Instant.parse("2027-01-06T12:00:00Z")),
                TextExercise(id = 4, dueDate = Instant.parse("2024-12-31T12:00:00Z"))
            )
        )

        assertEquals(
            listOf(
                WeekIndicator.Dated(2027, 1) to listOf(3L),
                WeekIndicator.Dated(2026, 53) to listOf(1L, 2L),
                WeekIndicator.Dated(2025, 1) to listOf(4L)
            ),
            groups.map { group -> group.indicator to group.items.map { it.id } }
        )
    }

    @Test
    fun `test GIVEN an individual due date WHEN grouping by week THEN the individual due date counts`() {
        val exercise = TextExercise(
            id = 1,
            dueDate = Instant.parse("2026-06-02T12:00:00Z"),
            studentParticipations = listOf(
                StudentParticipation.StudentParticipationImpl(
                    testRun = false,
                    individualDueDate = Instant.parse("2026-06-16T12:00:00Z")
                )
            )
        )

        assertEquals(WeekIndicator.Dated(2026, 25), groupByWeek(listOf(exercise)).single().indicator)
    }

    @Test
    fun `test GIVEN a lecture over two weeks WHEN grouping by week THEN the week of its start counts`() {
        val lecture = Lecture(
            id = 1,
            startDate = Instant.parse("2026-12-28T12:00:00Z"),
            endDate = Instant.parse("2027-01-04T12:00:00Z")
        )

        assertEquals(WeekIndicator.Dated(2026, 53), groupByWeek(listOf(lecture)).single().indicator)
    }

    private fun items(count: Int): List<Unit> {
        return List(count) { Unit }
    }
}