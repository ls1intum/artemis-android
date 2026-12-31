package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.content.Context
import android.icu.text.SimpleDateFormat
import android.text.format.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Instant

/**
 * Formats dates for a widget. They are absolute, because a widget cannot keep a relative text up to date.
 */
internal object CalendarWidgetDates {

    fun short(context: Context, instant: Instant): String = format(context, instant, "EEEdMMM")

    /**
     * Without abbreviations, for screen readers.
     */
    fun spoken(context: Context, instant: Instant): String = format(context, instant, "EEEEdMMMM")

    private fun format(context: Context, instant: Instant, dateSkeleton: String): String {
        val locale: Locale = context.resources.configuration.locales[0]
        val timeSkeleton = if (DateFormat.is24HourFormat(context)) "Hm" else "hm"
        val pattern = DateFormat.getBestDateTimePattern(locale, dateSkeleton + timeSkeleton)
        return SimpleDateFormat(pattern, locale).format(Date(instant.toEpochMilliseconds()))
    }
}
