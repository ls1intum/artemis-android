package de.tum.informatics.www1.artemis.native_app.feature.push.notification_model

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationNotificationConversationType
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Category(UnitTest::class)
class NotificationPriorityClassTest {

    private fun assertPriority(
        expected: NotificationPriorityClass,
        type: NotificationType,
        conversationType: CommunicationNotificationConversationType?
    ) {
        assertEquals(expected, type.priorityClass(conversationType), "$type / $conversationType")
    }

    @Test
    fun `classifies every notification type as in the shared table`() {
        assertPriority(
            NotificationPriorityClass.ANNOUNCEMENT,
            StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION,
            null
        )
        assertPriority(
            NotificationPriorityClass.ANNOUNCEMENT,
            StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION,
            CommunicationNotificationConversationType.CHANNEL
        )
        assertPriority(
            NotificationPriorityClass.DIRECT_MESSAGE,
            StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
            CommunicationNotificationConversationType.ONE_TO_ONE_CHAT
        )
        assertPriority(
            NotificationPriorityClass.DIRECT_MESSAGE,
            StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
            CommunicationNotificationConversationType.GROUP_CHAT
        )
        assertPriority(
            NotificationPriorityClass.CHAT,
            StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
            CommunicationNotificationConversationType.CHANNEL
        )
        assertPriority(
            NotificationPriorityClass.CHAT,
            StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
            null
        )
        assertPriority(
            NotificationPriorityClass.MENTION,
            ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION,
            null
        )
        assertPriority(
            NotificationPriorityClass.MENTION,
            ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION,
            CommunicationNotificationConversationType.ONE_TO_ONE_CHAT
        )
        assertPriority(
            NotificationPriorityClass.CHAT,
            ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION,
            null
        )
        assertPriority(
            NotificationPriorityClass.CHAT,
            ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION,
            CommunicationNotificationConversationType.ONE_TO_ONE_CHAT
        )
        assertPriority(
            NotificationPriorityClass.OTHER,
            StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION,
            null
        )
        assertPriority(
            NotificationPriorityClass.OTHER,
            StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION,
            null
        )
        assertPriority(
            NotificationPriorityClass.OTHER,
            StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION,
            null
        )
        assertPriority(
            NotificationPriorityClass.OTHER,
            GeneralNotificationType.QUIZ_EXERCISE_STARTED_NOTIFICATION,
            null
        )
        assertPriority(
            NotificationPriorityClass.OTHER,
            GeneralNotificationType.NEW_EXERCISE_NOTIFICATION,
            null
        )
        assertPriority(
            NotificationPriorityClass.OTHER,
            UnknownNotificationType,
            null
        )
    }

    @Test
    fun `every general notification type is OTHER`() {
        GeneralNotificationType.entries.forEach { type ->
            assertPriority(NotificationPriorityClass.OTHER, type, null)
        }
    }

    @Test
    fun `isConversation is true exactly for ranks 1 to 4`() {
        NotificationPriorityClass.entries.forEach { priorityClass ->
            val rank = priorityClass.ordinal + 1

            if (rank in 1..4) {
                assertTrue(priorityClass.isConversation, "$priorityClass")
            } else {
                assertFalse(priorityClass.isConversation, "$priorityClass")
            }
        }
    }

    @Test
    fun `sort keys order the priority classes by rank`() {
        val sortKeys = NotificationPriorityClass.entries.map { it.sortKey }
        assertEquals(sortKeys.sorted(), sortKeys)
        assertEquals(sortKeys.distinct(), sortKeys)
    }
}
