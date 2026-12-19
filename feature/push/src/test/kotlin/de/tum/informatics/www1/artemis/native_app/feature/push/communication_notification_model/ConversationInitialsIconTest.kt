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
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.ProfilePictureData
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
 * A conversation without a profile picture is shown with the initials and the color of the placeholder of the app.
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
        val participants = load(CommunicationNotificationConversationType.ONE_TO_ONE_CHAT, conversationName = "Other Person")

        assertEquals(placeholderColor(6, "Other Person"), participants.iconColor())
    }

    @Test
    fun `a channel shows the initials of its name`() = runTest {
        val participants = load(CommunicationNotificationConversationType.CHANNEL, conversationName = "random")

        assertEquals(placeholderColor(11, "random"), participants.iconColor())
    }

    @Test
    fun `a group chat shows the initials of its name`() = runTest {
        val participants = load(CommunicationNotificationConversationType.GROUP_CHAT, conversationName = "Study Group")

        assertEquals(placeholderColor(11, "Study Group"), participants.iconColor())
    }

    @Test
    fun `a direct message with only own messages shows the initials of its name`() = runTest {
        val participants = load(CommunicationNotificationConversationType.ONE_TO_ONE_CHAT, conversationName = "Other Person", userId = "6")

        assertEquals(placeholderColor(11, "Other Person"), participants.iconColor())
    }

    @Test
    fun `a conversation without name shows the icon of the app`() = runTest {
        listOf(null, " ").forEach { name ->
            val participants = load(CommunicationNotificationConversationType.CHANNEL, conversationName = name)

            assertEquals(IconCompat.TYPE_RESOURCE, participants.icon.type)
        }
    }

    private suspend fun load(
        conversationType: CommunicationNotificationConversationType,
        conversationName: String?,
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
        conversationType = conversationType,
        conversationName = conversationName,
        conversationId = 11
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
