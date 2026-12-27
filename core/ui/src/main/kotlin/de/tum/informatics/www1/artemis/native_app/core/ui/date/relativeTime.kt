package de.tum.informatics.www1.artemis.native_app.core.ui.date

import android.icu.text.DateFormat
import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import java.time.Period
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import java.util.Date
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Format the given time relative to now and update as often as relevant.
 * @param formatSeconds if second precision should be used or minute precision.
 * @param alwaysRelative if a time more than a week away is given in weeks, months or years instead of as a date.
 */
@Composable
fun getRelativeTime(
    to: Instant,
    clock: Clock = Clock.System,
    formatSeconds: Boolean = false,
    showDate: Boolean = true,
    showDateAndTime: Boolean = false,
    alwaysRelative: Boolean = false
): CharSequence {
    val isShowDateParameterCombinationIllegal = showDateAndTime && !showDate
    require(!isShowDateParameterCombinationIllegal)

    val timeDifferenceBelowOneMinuteString =
        stringResource(id = R.string.time_difference_under_one_minute)

    val flow = remember(to, clock, timeDifferenceBelowOneMinuteString) {
        flow {
            while (true) {
                val now = clock.now()

                val timeDifference = (now - to).absoluteValue

                if (timeDifference >= 1.days && !showDate) {
                    emit(
                        to.format(DateFormats.OnlyTime.format)
                    )
                } else if (timeDifference >= 1.days && showDateAndTime) {
                    emit(
                        to.format(DateFormats.DefaultDateAndTime.format)
                    )
                } else if (timeDifference >= 7.days && alwaysRelative) {
                    emit(formatInWeeksOrLonger(to, now))
                } else if (formatSeconds || timeDifference >= 1.minutes) {
                    emit(
                        DateUtils.getRelativeTimeSpanString(
                            to.toEpochMilliseconds(),
                            now.toEpochMilliseconds(),
                            0L,
                            DateUtils.FORMAT_ABBREV_RELATIVE
                        )
                    )
                } else {
                    emit(timeDifferenceBelowOneMinuteString)
                }

                when {
                    timeDifference < 1.minutes && formatSeconds -> {
                        delay(1.seconds)
                    }

                    timeDifference < 1.hours -> {
                        // Wait until the next minute
                        val passedMinutes = timeDifference.inWholeMinutes
                        val waitUntil = to + (passedMinutes + 1).minutes
                        delay(waitUntil - now)
                    }

                    else -> {
                        // update every hour
                        val passedHours = timeDifference.inWholeHours
                        val waitUntil = to + (passedHours + 1).hours
                        delay(waitUntil - now)
                    }
                }
            }
        }
    }

    return flow.collectAsState(initial = "").value
}

/** [DateUtils] formats a time that is more than a week away as a date. */
private fun formatInWeeksOrLonger(to: Instant, now: Instant): String {
    val earlier = minOf(to, now).toJavaInstant().atZone(ZoneId.systemDefault()).toLocalDate()
    val later = maxOf(to, now).toJavaInstant().atZone(ZoneId.systemDefault()).toLocalDate()
    val period = Period.between(earlier, later)
    val (count, unit) = when {
        period.years > 0 -> period.years to RelativeUnit.YEARS
        period.months > 0 -> period.months to RelativeUnit.MONTHS
        else -> (period.days / 7).coerceAtLeast(1) to RelativeUnit.WEEKS
    }
    val direction = if (to < now) Direction.LAST else Direction.NEXT
    return RelativeDateTimeFormatter.getInstance().format(count.toDouble(), direction, unit)
}

fun Instant.format(f: DateFormat) = f.format(Date.from(this.toJavaInstant()))