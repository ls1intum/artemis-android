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
