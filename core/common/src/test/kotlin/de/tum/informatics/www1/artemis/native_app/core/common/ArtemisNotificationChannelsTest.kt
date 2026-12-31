package de.tum.informatics.www1.artemis.native_app.core.common

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ArtemisNotificationChannelsTest {

    private lateinit var context: Context
    private lateinit var manager: NotificationManager

    private val communicationId = "communication-notification-channel"
    private val miscId = "misc-notification-channel"

    private val newChannelIds = listOf(
        "announcement-notification-channel",
        "direct-message-notification-channel",
        "mention-notification-channel"
    )

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        manager = context.getSystemService(NotificationManager::class.java)
    }

    @Test
    fun `fresh install creates all five channels with their importance`() {
        ArtemisNotificationChannels.createAll(context)

        newChannelIds.forEach { id ->
            assertEquals(id, NotificationManager.IMPORTANCE_HIGH, importanceOf(id))
        }
        assertEquals(NotificationManager.IMPORTANCE_HIGH, importanceOf(communicationId))
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, importanceOf(miscId))
    }

    @Test
    fun `new channels inherit a lowered communication channel`() {
        createCommunication(NotificationManager.IMPORTANCE_LOW)

        ArtemisNotificationChannels.createAll(context)

        newChannelIds.forEach { id ->
            assertEquals(id, NotificationManager.IMPORTANCE_LOW, importanceOf(id))
        }
    }

    @Test
    fun `new channels start blocked when communication was blocked`() {
        createCommunication(NotificationManager.IMPORTANCE_NONE)

        ArtemisNotificationChannels.createAll(context)

        newChannelIds.forEach { id ->
            assertEquals(id, NotificationManager.IMPORTANCE_NONE, importanceOf(id))
        }
    }

    @Test
    fun `inheritance is capped at high`() {
        createCommunication(NotificationManager.IMPORTANCE_MAX)

        ArtemisNotificationChannels.createAll(context)

        newChannelIds.forEach { id ->
            assertEquals(id, NotificationManager.IMPORTANCE_HIGH, importanceOf(id))
        }
    }

    @Test
    fun `existing new channels are left alone`() {
        ArtemisNotificationChannels.createAll(context)
        createCommunication(NotificationManager.IMPORTANCE_LOW)

        ArtemisNotificationChannels.createAll(context)

        newChannelIds.forEach { id ->
            assertEquals(id, NotificationManager.IMPORTANCE_HIGH, importanceOf(id))
        }
    }

    @Test
    fun `communication keeps its importance and gets the new label`() {
        createCommunication(NotificationManager.IMPORTANCE_LOW)

        ArtemisNotificationChannels.createAll(context)

        val channel = manager.getNotificationChannel(communicationId)
        assertEquals("Chats", channel.name.toString())
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
    }

    @Test
    fun `every channel is in its group`() {
        ArtemisNotificationChannels.createAll(context)

        assertEquals(
            listOf("communication-notification-channel-group", "course-updates-notification-channel-group"),
            manager.notificationChannelGroups.map { it.id }.sorted()
        )
        assertEquals("course-updates-notification-channel-group", manager.getNotificationChannel(miscId).group)
        (newChannelIds + communicationId).forEach { id ->
            assertEquals(id, "communication-notification-channel-group", manager.getNotificationChannel(id).group)
        }
    }

    @Test
    fun `an existing channel keeps the importance chosen by the user when it gets its group`() {
        createCommunication(NotificationManager.IMPORTANCE_LOW)

        ArtemisNotificationChannels.createAll(context)

        assertEquals(NotificationManager.IMPORTANCE_LOW, importanceOf(communicationId))
        assertEquals("communication-notification-channel-group", manager.getNotificationChannel(communicationId).group)
    }

    private fun importanceOf(id: String): Int = manager.getNotificationChannel(id).importance

    private fun createCommunication(importance: Int) {
        manager.createNotificationChannel(
            NotificationChannel(communicationId, "Communication", importance)
        )
    }
}
