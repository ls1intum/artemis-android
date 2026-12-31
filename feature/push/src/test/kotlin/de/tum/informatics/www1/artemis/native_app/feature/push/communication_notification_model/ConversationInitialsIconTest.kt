package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import coil3.request.ErrorResult
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.material.colors.CourseColors
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.ProfilePictureData
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ConversationIcon
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ConversationParticipants
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.InitialsIcon
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * A direct message whose other person has no profile picture is shown with the initials and the color of the
 * placeholder of the app, every other conversation without avatar with the icon of the app. Announcements, channels
 * and group chats show a symbol of their kind.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConversationInitialsIconTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val artemisImageProvider: ArtemisImageProvider = mockk {
        coEvery { loadArtemisImage(any(), any()) } returns mockk<ErrorResult>(relaxed = true)
    }

    @Test
    fun `the initials are white on a circle in the color of the placeholder`() {
        val bitmap = bitmapOf(assertNotNull(InitialsIcon.create(6, "Other Person")))

        assertEquals(placeholderColor(6, "Other Person"), bitmap.getPixel(InitialsIcon.SIZE_PX / 2, InitialsIcon.SIZE_PX / 10))
        // Outside of the circle.
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(0, 0))
        assertTrue(bitmap.hasWhitePixel(), "The initials are drawn in white")
    }

    @Test
    fun `a blank name has no initials`() {
        assertNull(InitialsIcon.create(6, " "))
    }

    @Test
    fun `a direct message without avatar shows the initials of the other person`() = runTest {
        val participants = load(CommunicationNotificationConversationType.ONE_TO_ONE_CHAT)

        assertEquals(placeholderColor(6, "Other Person"), participants.iconColor())
    }

    @Test
    fun `channels and group chats show the icon of the app`() = runTest {
        listOf(CommunicationNotificationConversationType.CHANNEL, CommunicationNotificationConversationType.GROUP_CHAT).forEach { type ->
            assertEquals(IconCompat.TYPE_RESOURCE, load(type).icon.type)
        }
    }

    @Test
    fun `a direct message with only own messages shows the icon of the app`() = runTest {
        val participants = load(CommunicationNotificationConversationType.ONE_TO_ONE_CHAT, userId = "6")

        assertEquals(IconCompat.TYPE_RESOURCE, participants.icon.type)
    }

    @Test
    fun `announcements, channels and group chats show a symbol on the circle of the app color`() = runTest {
        val participants = load(CommunicationNotificationConversationType.ONE_TO_ONE_CHAT)
        listOf(
            communication(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, "channel"),
            communication(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, "channel"),
            communication(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, "groupChat"),
            // The push of a channel event carries no conversation type.
            communication(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, null)
        ).forEach { communication ->
            val icon = ConversationIcon.of(context, communication, participants)
            assertEquals(IconCompat.TYPE_BITMAP, icon.type)
            val bitmap = bitmapOf(icon)
            assertEquals(
                CourseColors.artemisDefaultColor.toArgb(),
                bitmap.getPixel(InitialsIcon.SIZE_PX / 2, InitialsIcon.SIZE_PX / 30),
                communication.conversationTypeString
            )
            assertTrue(bitmap.hasWhitePixel(), "The symbol is drawn in white")
        }
    }

    @Test
    fun `a direct message shows the other person`() = runTest {
        val participants = load(CommunicationNotificationConversationType.ONE_TO_ONE_CHAT)
        val icon = ConversationIcon.of(
            context,
            communication(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, "oneToOneChat"),
            participants
        )

        assertEquals(participants.icon, icon)
    }

    private fun communication(type: StandalonePostCommunicationNotificationType, conversationType: String?) =
        PushCommunicationEntity(
            kind = PushCommunicationKind.CONVERSATION,
            parentId = 11,
            notificationId = 1,
            notificationTypeString = type.name,
            courseTitle = "Test Course",
            containerTitle = "random",
            targetString = "{}",
            conversationTypeString = conversationType
        )

    private suspend fun load(
        conversationType: CommunicationNotificationConversationType,
        userId: String = "5"
    ): ConversationParticipants = ConversationParticipants.load(
        context = context,
        artemisImageProvider = artemisImageProvider,
        messages = listOf(
            CommunicationMessageEntity(
                communicationKind = PushCommunicationKind.CONVERSATION,
                communicationParentId = 11,
                text = "text",
                authorId = "6",
                authorName = "Other Person",
                authorImageUrl = null,
                date = Clock.System.now()
            )
        ),
        userId = userId,
        conversationType = conversationType
    )

    private fun ConversationParticipants.iconColor(): Int {
        assertEquals(IconCompat.TYPE_BITMAP, icon.type)
        return bitmapOf(icon).getPixel(InitialsIcon.SIZE_PX / 2, InitialsIcon.SIZE_PX / 10)
    }

    private fun placeholderColor(seed: Long, name: String): Int =
        ProfilePictureData.InitialsPlaceholder(seed, name).backgroundColor.toArgb()

    private fun bitmapOf(icon: IconCompat): Bitmap =
        assertNotNull(icon.loadDrawable(context)).toBitmap(InitialsIcon.SIZE_PX, InitialsIcon.SIZE_PX)

    private fun Bitmap.hasWhitePixel(): Boolean {
        val center = InitialsIcon.SIZE_PX / 2
        val quarter = InitialsIcon.SIZE_PX / 4
        return (center - quarter until center + quarter).any { x ->
            (center - quarter until center + quarter).any { y -> getPixel(x, y) == Color.WHITE }
        }
    }
}
