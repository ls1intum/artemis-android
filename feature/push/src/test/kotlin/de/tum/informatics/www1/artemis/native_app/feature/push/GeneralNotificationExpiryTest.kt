package de.tum.informatics.www1.artemis.native_app.feature.push

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.GeneralNotificationExpiry
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

@Category(UnitTest::class)
class GeneralNotificationExpiryTest {

    private val now = Instant.parse("2026-12-21T10:00:00Z")

    @Test
    fun `an exercise notification is removed at the due date`() {
        listOf(
            GeneralNotificationType.NEW_EXERCISE_NOTIFICATION,
            GeneralNotificationType.EXERCISE_UPDATED_NOTIFICATION,
            GeneralNotificationType.QUIZ_EXERCISE_STARTED_NOTIFICATION
        ).forEach { type ->
            assertEquals(2 * 60 * 60 * 1000L, GeneralNotificationExpiry.timeoutMillis(type, "2026-12-21T12:00:00Z", now), "$type")
        }
    }

    @Test
    fun `a due date with an offset is understood`() {
        assertEquals(
            60 * 60 * 1000L,
            GeneralNotificationExpiry.timeoutMillis(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION, "2026-12-21T12:00:00+01:00", now)
        )
    }

    @Test
    fun `a due date as the server writes it is understood`() {
        val type = GeneralNotificationType.NEW_EXERCISE_NOTIFICATION
        val hour = 60 * 60 * 1000L
        assertEquals(hour, GeneralNotificationExpiry.timeoutMillis(type, "21.12.2026 12:00 CET", now))
        assertEquals(2 * hour, GeneralNotificationExpiry.timeoutMillis(type, "21.12.2026 12:00 UTC", now))

        val summer = Instant.parse("2026-07-01T10:00:00Z")
        assertEquals(hour, GeneralNotificationExpiry.timeoutMillis(type, "01.07.2026 13:00 CEST", summer))
    }

    @Test
    fun `a due date in an unknown time zone or format does not remove the notification`() {
        val type = GeneralNotificationType.NEW_EXERCISE_NOTIFICATION
        // "IST" is the time of India, Israel or Ireland.
        listOf("21.12.2026 12:00 IST", "21.12.2026 12:00", "31.02.2026 25:00 CET", "12/21/2026 12:00 CET", "-").forEach { dueDate ->
            assertNull(GeneralNotificationExpiry.timeoutMillis(type, dueDate, now), dueDate)
        }
    }

    @Test
    fun `a notification without a usable due date in the future stays`() {
        val type = GeneralNotificationType.NEW_EXERCISE_NOTIFICATION
        assertNull(GeneralNotificationExpiry.timeoutMillis(type, null, now))
        assertNull(GeneralNotificationExpiry.timeoutMillis(type, "", now))
        assertNull(GeneralNotificationExpiry.timeoutMillis(type, "tomorrow", now))
        assertNull(GeneralNotificationExpiry.timeoutMillis(type, "2026-12-21T09:00:00Z", now))
        assertNull(GeneralNotificationExpiry.timeoutMillis(type, "2026-12-21T10:00:00Z", now))
    }

    @Test
    fun `other notifications stay`() {
        assertNull(
            GeneralNotificationExpiry.timeoutMillis(GeneralNotificationType.EXERCISE_ASSESSED_NOTIFICATION, "2026-12-21T12:00:00Z", now)
        )
    }
}
