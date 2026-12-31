package de.tum.informatics.www1.artemis.native_app.feature.exercise_view.viewresult

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult.reviewDate
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import java.util.TimeZone
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ReviewDateTest {

    @Test
    fun `the date of a submission names the month and the whole year`() {
        assertContains(assertNotNull(reviewDate(DATE)), "Oct 15, 2026")
    }

    @Test
    fun `a new language and time zone are used right away`() {
        val locale = Locale.getDefault()
        val timeZone = TimeZone.getDefault()
        try {
            reviewDate(DATE)
            Locale.setDefault(Locale.GERMANY)
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))

            assertEquals("15.10.2026, 21:17", reviewDate(DATE))
        } finally {
            Locale.setDefault(locale)
            TimeZone.setDefault(timeZone)
        }
    }

    @Test
    fun `a date that cannot be read is left out`() {
        assertNull(reviewDate("yesterday"))
    }

    private companion object {
        const val DATE = "2026-10-15T12:17:00Z"
    }
}
