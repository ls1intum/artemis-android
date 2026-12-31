package de.tum.informatics.www1.artemis.native_app.feature.push.notification_text

import android.content.Context
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationNotificationPlaceholderContent
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationText
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ConversationParticipants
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
    fun `direct message title is the other person`() {
        val title = title(
            communication(
                type = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION.name,
                containerTitle = "Markus Paulsen",
                conversationType = "oneToOneChat"
            )
        )

        assertEquals("Markus Paulsen", title)
    }

    @Test
    fun `direct message without stored name is titled with the sender`() {
        val title = title(
            communication(
                type = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION.name,
                containerTitle = null,
                conversationType = "oneToOneChat"
            ),
            participants = participants("Paula Lorem")
        )

        assertEquals("Paula Lorem", title)
    }

    @Test
    fun `direct message without any name is titled as a direct message`() {
        val title = title(
            communication(
                type = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION.name,
                containerTitle = " ",
                conversationType = "oneToOneChat"
            )
        )

        assertEquals("Direct message", title)
    }

    @Test
    fun `channel title is the channel only`() {
        val title = title(
            communication(
                type = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION.name,
                containerTitle = "random",
                conversationType = "channel"
            )
        )

        assertEquals("random", title)
    }

    @Test
    fun `channel without name is titled with the course`() {
        val title = title(
            communication(
                type = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION.name,
                containerTitle = null,
                conversationType = "channel"
            )
        )

        assertEquals("Test Course", title)
    }

    @Test
    fun `group chat title replaces the member list`() {
        val title = title(
            communication(
                type = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION.name,
                containerTitle = "Doris Dolor, Lena Lorem, Markus Paulsen",
                conversationType = "groupChat"
            )
        )

        assertEquals("Group chat", title)
    }

    @Test
    fun `announcement title uses the announcement string`() {
        val title = title(
            communication(
                type = StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION.name,
                containerTitle = "New Announcement Post",
                conversationType = "channel"
            )
        )

        assertEquals("Announcement", title)
    }

    @Test
    fun `thread title keeps the reply format`() {
        val title = title(
            communication(
                type = ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION.name,
                containerTitle = "random",
                conversationType = null
            )
        )

        assertEquals("Re: random", title)
    }

    @Test
    fun `thread takes the title of its stored conversation`() {
        val title = title(
            communication(
                type = ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION.name,
                containerTitle = "Markus Paulsen",
                conversationType = null
            ),
            conversation = communication(
                type = StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION.name,
                containerTitle = "New Announcement Post",
                conversationType = "channel"
            )
        )

        assertEquals("Re: Announcement", title)
    }

    @Test
    fun `mention in a top-level message is not titled as a reply`() {
        val title = title(
            communication(
                type = ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION.name,
                containerTitle = "random",
                conversationType = null,
                kind = PushCommunicationKind.CONVERSATION
            )
        )

        assertEquals("random", title)
    }

    @Test
    fun `mention in a reply is titled as a reply`() {
        val title = title(
            communication(
                type = ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION.name,
                containerTitle = "random",
                conversationType = null,
                kind = PushCommunicationKind.THREAD
            )
        )

        assertEquals("Re: random", title)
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

    private fun title(
        communication: PushCommunicationEntity,
        participants: ConversationParticipants = participants(),
        conversation: PushCommunicationEntity? = null
    ): String = CommunicationNotificationText.conversationTitle(context, communication, participants, conversation)

    private fun participants(vararg names: String) = ConversationParticipants(
        people = names.mapIndexed { index, name ->
            Person.Builder()
                .setKey(index.toString())
                .setName(name)
                .build()
        },
        icon = IconCompat.createWithResource(context, R.drawable.push_notification_icon)
    )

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
