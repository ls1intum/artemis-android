package de.tum.informatics.www1.artemis.native_app.feature.iris.list

import androidx.annotation.StringRes
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSessionSummary
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.time.Instant
import kotlin.time.toJavaInstant

internal enum class IrisSessionGroup(@param:StringRes val title: Int) {
    Today(R.string.iris_group_today),
    Yesterday(R.string.iris_group_yesterday),
    Last7Days(R.string.iris_group_last_7_days),
    Last30Days(R.string.iris_group_last_30_days),
    Older(R.string.iris_group_older)
}

/**
 * Groups by calendar days in [zone]. Keeps the order of the sessions, and leaves out empty groups.
 */
internal fun List<IrisSessionSummary>.groupedByAge(
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()
): Map<IrisSessionGroup, List<IrisSessionSummary>> = groupBy { session ->
    val age = ChronoUnit.DAYS.between(session.lastUsed.toLocalDate(zone), today)
    when {
        age <= 0 -> IrisSessionGroup.Today
        age == 1L -> IrisSessionGroup.Yesterday
        age <= 7 -> IrisSessionGroup.Last7Days
        age <= 30 -> IrisSessionGroup.Last30Days
        else -> IrisSessionGroup.Older
    }
}.toSortedMap()

private fun Instant.toLocalDate(zone: ZoneId): LocalDate = toJavaInstant().atZone(zone).toLocalDate()
