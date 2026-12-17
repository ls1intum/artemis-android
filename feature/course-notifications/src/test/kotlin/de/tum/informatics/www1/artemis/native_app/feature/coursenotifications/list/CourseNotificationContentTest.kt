package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.list

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.CourseNotificationContent
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.toListContent
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationPlainTextRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The rows show what the iOS app shows: title, subtitle and body, with the texts the push notifications use.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationContentTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val renderer = NotificationPlainTextRenderer(context)

    @Test
    fun `a new message shows the author as subtitle and the message as plain text`() {
        val post = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis10Page)[0]

        val content = post.toListContent(context, renderer::toPlainText)

        assertEquals("New Message", content?.title)
        assertEquals("Ada Lovelace", content?.subtitle)
        assertEquals("Is the deadline tomorrow?", content?.body)
        assertEquals(CourseNotificationContent.Author(44L, "Ada Lovelace", null), content?.author)
    }

    @Test
    fun `a reply shows the reply author and the reply`() {
        val answer = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis9Page).single()

        val content = answer.toListContent(context, renderer::toPlainText)

        assertEquals("New Reply", content?.title)
        assertEquals("Alan Turing", content?.subtitle)
        assertEquals("Answer with code", content?.body)
    }

    @Test
    fun `being added to a channel names the channel`() {
        val added = CourseNotificationFixtures.notification(
            notificationId = 4,
            type = "addedToChannelNotification",
            category = "COMMUNICATION",
            parameters = """{"channelName":"random","channelModerator":"Grace Hopper","channelId":3}"""
        )

        val content = added.toListContent(context, renderer::toPlainText)

        assertEquals("Added to Channel", content?.title)
        assertNull(content?.subtitle)
        assertEquals("You were added to random.", content?.body)
        assertNull(content?.author)
    }

    @Test
    fun `a general notification shows the title and text of its push notification`() {
        val exercise = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis10Page)[1]

        val content = exercise.toListContent(context, renderer::toPlainText)

        assertEquals("Exercise Released", content?.title)
        assertEquals("A new exercise Strategy Pattern got released.", content?.body)
    }

    @Test
    fun `a type this version does not know is not displayed`() {
        val iris = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis10Page)[2]

        assertNull(iris.toListContent(context, renderer::toPlainText))
    }

    @Test
    fun `a mention in a post has no author id and shows no icon`() {
        val mention = CourseNotificationFixtures.notification(
            notificationId = 12,
            type = "newMentionNotification",
            category = "COMMUNICATION",
            parameters = """{"postId":90037,"postMarkdownContent":"Hi @Ada","postAuthorName":"Alan Turing","channelId":12}"""
        )

        val content = mention.toListContent(context, renderer::toPlainText)

        assertEquals("Hi @Ada", content?.body)
        assertNull(content?.author)
    }
}
