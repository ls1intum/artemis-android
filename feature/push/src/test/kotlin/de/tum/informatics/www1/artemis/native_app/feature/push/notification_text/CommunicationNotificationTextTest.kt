package de.tum.informatics.www1.artemis.native_app.feature.push.notification_text

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationNotificationPlaceholderContent
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationText
import io.noties.markwon.Markwon
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CommunicationNotificationTextTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val markwon: Markwon = CommunicationNotificationText.createPlainTextMarkwon(context)

    @Test
    fun `emphasis and inline code markup is removed`() {
        assertPlainText("fett kursiv code", "**fett** _kursiv_ `code`")
    }

    @Test
    fun `escaped brackets are shown without backslashes`() {
        assertPlainText("[Push-Test 2] Tipp", "\\[Push-Test 2\\] Tipp")
    }

    @Test
    fun `links show their text`() {
        assertPlainText("Link", "[Link](https://www.tum.de)")
    }

    @Test
    fun `umlauts and emoji are kept`() {
        assertPlainText("Ümläute ß 😀", "Ümläute ß 😀")
    }

    @Test
    fun `line breaks and list items are kept as separate lines`() {
        val text = plainText("Zweite Zeile\n\n- Punkt 1\n- Punkt 2")

        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        assertEquals("Zweite Zeile", lines.first())
        assert(lines.any { it.endsWith("Punkt 1") }) { text }
        assert(lines.any { it.endsWith("Punkt 2") }) { text }
        assert(!text.contains("- Punkt")) { text }
    }

    @Test
    fun `html tags are removed`() {
        assertPlainText("bold", "<b>bold</b>")
        assertPlainText("Important update", "<p>Important update</p>")
        assertPlainText("First\nSecond", "<p>First</p><p>Second</p>")
        assertPlainText("Tom & Jerry", "<p>Tom &amp; Jerry</p>")
        assertPlainText("Update", "<p title=\"1 > 0\">Update</p>")
    }

    @Test
    fun `single line breaks are kept`() {
        assertPlainText("Titel\nAnkuendigung", "Titel\nAnkuendigung")
    }

    @Test
    fun `non breaking spaces written by the user are kept`() {
        assertPlainText("10\u00A0kg", "10\u00A0kg")
    }

    @Test
    fun `user mentions show the full name like the conversation`() {
        assertPlainText(
            "Hallo @Test User 1 Artemis",
            "Hallo [user]Test User 1 Artemis(artemis_test_user_1)[/user]"
        )
    }

    @Test
    fun `user mentions without full name show the login`() {
        assertPlainText("Hallo @artemis_test_user_1", "Hallo [user](artemis_test_user_1)[/user]")
    }

    @Test
    fun `markdown characters in mentioned names are shown as text`() {
        assertPlainText(
            "Hallo @[Alice](away) und @*Bob*_",
            "Hallo [user][Alice](alice)[/user](away) und [user]*Bob*_(bob)[/user]"
        )
    }

    @Test
    fun `spaces inside inline code are kept`() {
        assertPlainText("x a  b y", "x `a  b` y")
    }

    @Test
    fun `image markup does not leak into the text`() {
        val image = plainText("Bild: ![diagram](https://example.org/image.png)")
        assert(!image.contains("](")) { image }
        assert(!image.contains("https://example.org/image.png")) { image }

        val imageWithoutAlternativeText = plainText("![](https://example.org/image.png)")
        assert(!imageWithoutAlternativeText.contains("https://example.org/image.png")) { imageWithoutAlternativeText }
    }

    @Test
    fun `table contents are kept`() {
        val table = plainText("| Name | Punkte |\n|---|---|\n| Anna | 2 |")
        listOf("Name", "Punkte", "Anna", "2").forEach { cell ->
            assert(table.contains(cell)) { table }
        }
    }

    @Test
    fun `direct message title is the course only`() {
        val title = CommunicationNotificationText.conversationTitle(
            context,
            communication(
                type = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION.name,
                containerTitle = "Markus Paulsen",
                conversationType = "oneToOneChat"
            )
        )

        assertEquals("Test Course", title)
    }

    @Test
    fun `channel title contains course and channel`() {
        val title = CommunicationNotificationText.conversationTitle(
            context,
            communication(
                type = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION.name,
                containerTitle = "random",
                conversationType = "channel"
            )
        )

        assertEquals("random (Test Course)", title)
    }

    @Test
    fun `announcement title uses the announcement string`() {
        val title = CommunicationNotificationText.conversationTitle(
            context,
            communication(
                type = StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION.name,
                containerTitle = "New Announcement Post",
                conversationType = null
            )
        )

        assertEquals("New Announcement (Test Course)", title)
    }

    @Test
    fun `thread title keeps the reply format`() {
        val title = CommunicationNotificationText.conversationTitle(
            context,
            communication(
                type = ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION.name,
                containerTitle = "random",
                conversationType = null
            )
        )

        assertEquals("Re: random (Test Course)", title)
    }

    @Test
    fun `mention in a top-level message is not titled as a reply`() {
        val title = CommunicationNotificationText.conversationTitle(
            context,
            communication(
                type = ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION.name,
                containerTitle = "random",
                conversationType = null,
                kind = PushCommunicationKind.CONVERSATION
            )
        )

        assertEquals("random (Test Course)", title)
    }

    @Test
    fun `mention in a reply is titled as a reply`() {
        val title = CommunicationNotificationText.conversationTitle(
            context,
            communication(
                type = ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION.name,
                containerTitle = "random",
                conversationType = null,
                kind = PushCommunicationKind.THREAD
            )
        )

        assertEquals("Re: random (Test Course)", title)
    }

    @Test
    fun `announcement without title has no leading line break`() {
        val content = CommunicationNotificationPlaceholderContent.fromNotificationsPlaceholders(
            type = StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION,
            notificationPlaceholders = listOf("Test Course", "", "Ankuendigung", "2026-12-03T19:35:20Z", "Markus Paulsen", "", "5", "64")
        )

        assertNotNull(content)
        assertEquals("Ankuendigung", content.messageContent)
    }

    @Test
    fun `announcement with title keeps title and content`() {
        val content = CommunicationNotificationPlaceholderContent.fromNotificationsPlaceholders(
            type = StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION,
            notificationPlaceholders = listOf("Test Course", "Titel", "Ankuendigung", "2026-12-03T19:35:20Z", "Markus Paulsen", "", "5", "64")
        )

        assertNotNull(content)
        assertEquals("Titel\nAnkuendigung", content.messageContent)
    }

    private fun plainText(markdown: String): String = CommunicationNotificationText.toPlainText(markdown, markwon)

    private fun assertPlainText(expected: String, markdown: String) {
        assertEquals(expected, plainText(markdown))
    }

    private fun communication(
        type: String,
        containerTitle: String?,
        conversationType: String?,
        kind: PushCommunicationKind = if (type == ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION.name) {
            PushCommunicationKind.THREAD
        } else {
            PushCommunicationKind.CONVERSATION
        }
    ) = PushCommunicationEntity(
        kind = kind,
        parentId = 1,
        notificationId = 1,
        notificationTypeString = type,
        courseTitle = "Test Course",
        containerTitle = containerTitle,
        targetString = "{}",
        conversationTypeString = conversationType
    )
}
