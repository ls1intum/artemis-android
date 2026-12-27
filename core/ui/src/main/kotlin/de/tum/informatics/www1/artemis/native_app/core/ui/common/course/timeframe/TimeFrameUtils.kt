package de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.studentDueDate
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import kotlin.time.Clock
import kotlin.time.Instant
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

const val MIN_NUMBER_OF_VISIBLE_ITEMS = 7

object TimeFrameUtils {
    fun <T> List<T>.groupByTimeFrame(
        now: Instant = Clock.System.now(),
        getStartDate: (T) -> Instant?,
        getEndDate: (T) -> Instant?,
        getSortDate: (T) -> Instant?,
        getTitle: (T) -> String?,
        isDueSoon: (T) -> Boolean = { false }
    ): List<TimeFrame<T>> {
        if (isEmpty()) return emptyList()

        val (futureRelease, notFutureRelease) = partition { item ->
            val start = getStartDate(item)
            val end = getEndDate(item)
            val release = getStartDate(item)
            start == null && end == null && release != null && release > now
        }

        val (past, notPast) = notFutureRelease.partition { item ->
            val start = getStartDate(item)
            val end = getEndDate(item)
            (start == null || start < now) && (end != null && end < now)
        }

        val (noDate, dated) = notPast.partition { item ->
            val start = getStartDate(item)
            val end = getEndDate(item)
            val release = getStartDate(item)
            (start == null || start < now) && end == null && (release == null || release <= now)
        }

        val (dueSoon, currentOrFuture) = dated.partition { item ->
            isDueSoon(item)
        }

        val (current, future) = currentOrFuture.partition { item ->
            val start = getStartDate(item)
            val end = getEndDate(item)
            val hasStarted = (start == null || start <= now)
            val notEnded = (end != null && end > now)
            hasStarted && notEnded
        }

        // Newest first. Items without a date come first, as the week without a date does, and are sorted by title.
        fun List<T>.sorted() = this.sortedWith(
            compareByDescending<T> { getSortDate(it) ?: Instant.DISTANT_FUTURE }
                .thenBy { getTitle(it).orEmpty().lowercase() }
        )

        val pastSorted = past.sorted()
        val currentSorted = current.sorted()
        val dueSoonSorted = dueSoon.sorted()
        val futureSorted = (futureRelease + future).sorted()
        val noDateSorted = noDate.sorted()

        val grouped = buildList {
            if (futureSorted.isNotEmpty()) add(TimeFrame.Future(futureSorted))
            if (dueSoonSorted.isNotEmpty()) add(TimeFrame.DueSoon(dueSoonSorted))
            if (currentSorted.isNotEmpty()) add(TimeFrame.Current(currentSorted))
            if (pastSorted.isNotEmpty()) add(TimeFrame.Past(pastSorted))
            if (noDateSorted.isNotEmpty()) add(TimeFrame.NoDate(noDateSorted))
        }

        return grouped
    }

    fun <T> groupByWeek(items: List<T>): List<WeeklyGroup<T>> {
        if (items.isEmpty()) return emptyList()

        val map = mutableMapOf<WeekIndicator, MutableList<T>>()

        for (item in items) {
            // Lectures belong to the week they start in, as in the web client.
            val date = when (item) {
                is Exercise -> item.studentDueDate
                is Lecture -> item.startDate ?: item.endDate
                else -> null
            }
            if (date == null) {
                map.getOrPut(WeekIndicator.NoDate) { mutableListOf() }.add(item)
            } else {
                val cal = Calendar.getInstance()
                cal.timeInMillis = date.toEpochMilliseconds()
                cal.firstDayOfWeek = Calendar.MONDAY
                cal.minimalDaysInFirstWeek = 4

                // The first days of January can belong to the last week of the previous year and vice versa.
                val indicator = WeekIndicator.Dated(
                    cal.weekYear,
                    cal.get(Calendar.WEEK_OF_YEAR)
                )

                map.getOrPut(indicator) { mutableListOf() }.add(item)
            }
        }

        return map
            .map { (indicator, bucketItems) -> WeeklyGroup(indicator, bucketItems) }
            .sortedByDescending { (indicator, _) ->
                toSortInstant(indicator)
            }
    }

    private fun Calendar.configureIsoWeek(year: Int, weekOfYear: Int) {
        clear()
        firstDayOfWeek = Calendar.MONDAY
        minimalDaysInFirstWeek = 4
        setWeekDate(year, weekOfYear, Calendar.MONDAY)
    }

    private fun computeWeekStartDate(indicator: WeekIndicator): Date? {
        return when (indicator) {
            is WeekIndicator.Dated -> {
                val cal = Calendar.getInstance()
                cal.configureIsoWeek(indicator.year, indicator.weekOfYear)
                cal.time
            }
            WeekIndicator.NoDate -> null
        }
    }

    private fun toSortInstant(indicator: WeekIndicator): Instant {
        val startDate = computeWeekStartDate(indicator)
            ?: return Instant.DISTANT_FUTURE
        return Instant.fromEpochMilliseconds(startDate.time)
    }

    @Composable
    fun WeekIndicator.toRangeString(): String {
        return when (this) {
            is WeekIndicator.Dated -> {
                val start = computeWeekStartDate(this) ?: return stringResource(R.string.course_sub_title_no_date)
                val cal = Calendar.getInstance().apply { time = start }
                cal.add(Calendar.DAY_OF_YEAR, 6)
                val end = cal.time

                val fmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                "${fmt.format(start)} - ${fmt.format(end)}"
            }

            WeekIndicator.NoDate -> {
                stringResource(R.string.course_sub_title_no_date)
            }
        }
    }

    fun defaultExpandedTimeFrames(
        timeFrameGroup: List<TimeFrame<*>>,
    ): Set<Class<out TimeFrame<*>>> {
        // Prio 1: Due soon + current
        val expanded = mutableSetOf<Class<out TimeFrame<*>>>().apply {
            add(TimeFrame.DueSoon::class.java)
            add(TimeFrame.Current::class.java)
        }

        val dueSoonCount = timeFrameGroup.filterIsInstance<TimeFrame.DueSoon<*>>().sumOf { it.items.size }
        val currentCount = timeFrameGroup.filterIsInstance<TimeFrame.Current<*>>().sumOf { it.items.size }
        var expandedItemCount = dueSoonCount + currentCount

        if (expandedItemCount >= MIN_NUMBER_OF_VISIBLE_ITEMS) {
            return expanded
        }

        // Prio 2: Future
        expanded.add(TimeFrame.Future::class.java)
        val futureCount = timeFrameGroup.filterIsInstance<TimeFrame.Future<*>>().sumOf { it.items.size }
        expandedItemCount += futureCount

        if (expandedItemCount >= MIN_NUMBER_OF_VISIBLE_ITEMS) {
            return expanded
        }

        // Prio 3: Past
        expanded.add(TimeFrame.Past::class.java)
        val pastCount = timeFrameGroup.filterIsInstance<TimeFrame.Past<*>>().sumOf { it.items.size }
        expandedItemCount += pastCount

        if (expandedItemCount >= MIN_NUMBER_OF_VISIBLE_ITEMS) {
            return expanded
        }

        // Prio 4: NoDate
        expanded.add(TimeFrame.NoDate::class.java)
        return expanded
    }

}