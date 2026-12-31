package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import android.content.ContextWrapper
import android.content.res.Resources
import android.net.Uri
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.FileUploadExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ModelingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.UnknownExercise
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.Faq
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.FaqState
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.model.FileUploadResponse
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.ReplyTextStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.StoredReplyDraft
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.allowsTopLevelMessages
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Text and images shared from another app to conversation 2 of course 1 become part of its top-level draft, nothing is
 * sent.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
// The other mode does not detect the format of an image.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConversationSharedTextTest {

    private val shares = PendingConversationShares()

    private val shareKey = PendingConversationShares.Key("artemis.example", 1, 2)

    private fun share(text: String, token: SessionToken = TOKEN) {
        shares.add(shareKey, text, token)
    }

    @Test
    fun `a share that opens the conversation is appended to its draft`() = runTest {
        share("Shared")
        val fixture = Fixture(this, shares)
        try {
            assertEquals("Shared", fixture.viewModel.newMessageText.value.text)
            assertEquals("Shared", fixture.storage.text(null))
            assertEquals(emptyMap(), shares.state.value.entries)
            // The caret follows the shared text.
            assertEquals(6, fixture.viewModel.newMessageText.value.selection.start)
            coVerify(exactly = 0) { fixture.createPost.createPost(any(), any(), any(), any(), any(), any()) }
        } finally { fixture.close() }
    }

    @Test
    fun `a share to the open conversation is appended after its stored draft`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.storage.updateStoredReplyText(TOKEN, "artemis.example", 1, 2, null, "Draft")
            runCurrent()

            share("Shared")
            runCurrent()

            assertEquals("Draft\n\nShared", fixture.viewModel.newMessageText.value.text)
            assertEquals("Draft\n\nShared", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `input typed before the share is kept in front of it`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            share("Shared")
            runCurrent()

            assertEquals("Typed\n\nShared", fixture.viewModel.newMessageText.value.text)
            assertEquals("Typed\n\nShared", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `input typed while its write is pending is kept in front of the share`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.storage.pauseWrites()
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            share("Shared")
            runCurrent()
            fixture.storage.resumeWrites()
            runCurrent()

            assertEquals("Typed\n\nShared", fixture.viewModel.newMessageText.value.text)
            assertEquals("Typed\n\nShared", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `input typed after the share continues the draft`() = runTest {
        share("Shared")
        val fixture = Fixture(this, shares)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Shared and typed"))
            runCurrent()

            assertEquals("Shared and typed", fixture.viewModel.newMessageText.value.text)
            assertEquals("Shared and typed", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `a send accepted after the share sends and clears the combined draft`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            share("Shared")
            runCurrent()

            val send = fixture.viewModel.createPost()
            runCurrent()

            assertNull(send.await())
            coVerify(exactly = 1) { fixture.createPost.createPost(TOKEN, 1, 2, "Typed\n\nShared") }
            assertEquals("", fixture.storage.text(null))
            assertEquals("", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `a share during an accepted send does not bring the sent text back`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.storage.pauseWrites()
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            val send = fixture.viewModel.createPost()
            share("Shared")
            runCurrent()
            fixture.storage.resumeWrites()
            runCurrent()

            assertNull(send.await())
            coVerify(exactly = 1) { fixture.createPost.createPost(TOKEN, 1, 2, "Typed") }
            assertEquals("Shared", fixture.storage.text(null))
            assertEquals("Shared", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `a taken share reaches the draft when the conversation is left meanwhile`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.storage.pauseWrites()
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            share("Shared")
            runCurrent()
            assertEquals(emptyMap(), shares.state.value.entries)

            fixture.disposeViewModel()
            fixture.storage.resumeWrites()
            runCurrent()

            assertEquals("Typed\n\nShared", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `a share is dropped when the account changes while the draft is busy`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.storage.pauseWrites()
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            share("Shared")
            runCurrent()

            fixture.signIn("other")
            fixture.storage.resumeWrites()
            runCurrent()

            assertEquals("Typed", fixture.storage.text(null))
            assertEquals("Typed", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `a share while a thread is open goes to the top-level draft`() = runTest {
        val fixture = Fixture(this, shares, initialPostId = StandalonePostId.ServerSideId(42))
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Thread reply"))
            share("Shared")
            runCurrent()

            assertEquals("Thread reply", fixture.viewModel.newMessageText.value.text)
            assertEquals("Shared", fixture.storage.text(null))
            assertEquals("Thread reply", fixture.storage.text(42))

            fixture.viewModel.updateOpenedThread(null)
            runCurrent()
            assertEquals("Shared", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `a share to a conversation without new messages is dropped`() = runTest {
        val closed = listOf(
            ChannelChat(id = 2, isArchived = true),
            ChannelChat(id = 2, isArchived = true, isChannelModerator = true),
            ChannelChat(id = 2, isAnnouncementChannel = true)
        )
        for (conversation in closed) {
            share("Shared")
            val fixture = Fixture(this, shares, conversation = conversation)
            try {
                assertEquals("", fixture.viewModel.newMessageText.value.text)
                assertEquals("", fixture.storage.text(null))
                assertEquals(emptyMap(), shares.state.value.entries)
                fixture.awaitToast("You cannot post in this conversation. What you shared was not added.")
                ShadowToast.reset()
            } finally { fixture.close() }
        }
    }

    @Test
    fun `a share to an announcement channel is appended for its moderators`() = runTest {
        val moderated = listOf(
            ChannelChat(id = 2, isAnnouncementChannel = true, isChannelModerator = true),
            ChannelChat(id = 2, isAnnouncementChannel = true, hasChannelModerationRights = true)
        )
        for (conversation in moderated) {
            share("Shared")
            val fixture = Fixture(this, shares, conversation = conversation)
            try {
                assertEquals("Shared", fixture.storage.text(null))
            } finally { fixture.close() }
        }
    }

    @Test
    fun `a share waits while the conversation cannot be loaded and is appended once it is`() = runTest {
        share("Shared")
        val fixture = Fixture(this, shares, conversation = null)
        try {
            // The conversation is retried a few times before it fails.
            advanceTimeBy(10_000)
            runCurrent()

            assertEquals("", fixture.storage.text(null))
            assertEquals(listOf("Shared"), shares.state.value.entries[shareKey]?.map { it.text })

            fixture.conversation = OneToOneChat(id = 2, members = emptyList())
            fixture.viewModel.onRequestReload()
            advanceTimeBy(10_000)
            runCurrent()

            assertEquals("Shared", fixture.storage.text(null))
            assertEquals(emptyMap(), shares.state.value.entries)
        } finally { fixture.close() }
    }

    @Test
    fun `a screen whose conversation cannot be loaded leaves the share to one that loads it`() = runTest {
        val failed = Fixture(this, shares, conversation = null)
        try {
            advanceTimeBy(10_000)
            runCurrent()
            share("Shared")
            runCurrent()

            val opened = Fixture(this, shares)
            try {
                assertEquals("Shared", opened.storage.text(null))
                assertEquals("", failed.storage.text(null))
            } finally { opened.disposeViewModel() }
        } finally { failed.close() }
    }

    @Test
    fun `leaving during the upload tells how many files were not added`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            shareFiles(listOf(image("a.png")))
            fixture.awaitDraft(link(1))
            fixture.pauseUploads()
            shareFiles(listOf(image("b.png"), image("c.png"), image("d.png")))
            fixture.awaitUploads(2)
            assertNull(ShadowToast.getLatestToast())

            fixture.disposeViewModel()

            fixture.awaitToast("3 of 3 files could not be added. You left the conversation.")
            assertEquals(2, fixture.uploads.size)
            assertEquals(link(1), fixture.storage.text(null))
            assertEquals(1, ShadowToast.shownToastCount())
        } finally { fixture.close() }
    }

    @Test
    fun `leaving while the link of a share is resolved tells that its file was not added`() = runTest {
        val fixture = referenceFixture(course = CompletableDeferred())
        try {
            shareFiles(listOf(image("a.png")), "$SERVER/courses/1/exercises/11")
            runCurrent()

            fixture.disposeViewModel()

            fixture.awaitToast("1 of 1 file could not be added. You left the conversation.")
            fixture.awaitDraft("$SERVER/courses/1/exercises/11")
            assertEquals(0, fixture.uploads.size)
        } finally { fixture.close() }
    }

    @Test
    fun `leaving after a logout during the upload shows nothing`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.pauseUploads()
            shareFiles(listOf(image("a.png"), image("b.png")))
            fixture.awaitUploads(1)

            fixture.signOut()
            fixture.disposeViewModel()
            repeat(5) {
                runCurrent()
                ShadowLooper.idleMainLooper()
            }

            assertNull(ShadowToast.getLatestToast())
        } finally { fixture.close() }
    }

    @Test
    fun `a share of another account is not taken`() = runTest {
        share("Shared", TOKEN.copy(loginName = "other"))
        val fixture = Fixture(this, shares)
        try {
            assertEquals("", fixture.storage.text(null))
            // It waits for the conversation that the other account opens, the end of its session drops it.
            assertEquals(listOf("Shared"), shares.state.value.entries[shareKey]?.map { it.text })
        } finally { fixture.close() }
    }

    @Test
    fun `a share is dropped when the account changed before the conversation took it`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.signIn("other")
            runCurrent()

            share("Shared")
            runCurrent()

            assertEquals("", fixture.storage.text(null))
            assertEquals(emptyMap(), shares.state.value.entries)
        } finally { fixture.close() }
    }

    @Test
    fun `a share is dropped when the user signed out before the conversation took it`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.signOut()
            runCurrent()

            share("Shared")
            runCurrent()

            assertEquals("", fixture.storage.text(null))
            assertEquals(emptyMap(), shares.state.value.entries)
        } finally { fixture.close() }
    }

    @Test
    fun `a share of the same server under another address is not taken`() = runTest {
        share("Shared", TOKEN.copy(serverUrl = "https://artemis.example/other/"))
        val fixture = Fixture(this, shares)
        try {
            assertEquals("", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `the draft grows to at most 5000 chars without splitting a character`() = runTest {
        val emoji = "\uD83D\uDE00"
        val fixture = Fixture(this, shares)
        try {
            val draft = "a".repeat(4990)
            fixture.viewModel.updateInitialReplyText(TextFieldValue(draft))
            // 4990 chars and the empty line leave room for 8 chars, the 8th is the first half of the emoji.
            share("b".repeat(7) + emoji + "c")
            runCurrent()

            assertEquals(draft + "\n\n" + "b".repeat(7), fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `a full draft stays as it is`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            val draft = "a".repeat(4998)
            fixture.viewModel.updateInitialReplyText(TextFieldValue(draft))
            share("Shared")
            runCurrent()

            assertEquals(draft, fixture.storage.text(null))
            assertEquals(emptyMap(), shares.state.value.entries)
            fixture.awaitToast("The draft is full.")
        } finally { fixture.close() }
    }

    @Test
    fun `a share is taken by the conversation it was shared to only`() = runTest {
        shares.add(shareKey.copy(conversationId = 3), "Elsewhere", TOKEN)
        val fixture = Fixture(this, shares)
        try {
            assertEquals("", fixture.storage.text(null))
            assertEquals(setOf(shareKey.copy(conversationId = 3)), shares.state.value.entries.keys)
        } finally { fixture.close() }
    }

    @Test
    fun `only conversations that accept new messages allow top-level messages`() {
        assertTrue(OneToOneChat(id = 2).allowsTopLevelMessages())
        assertTrue(GroupChat(id = 2).allowsTopLevelMessages())
        assertTrue(ChannelChat(id = 2).allowsTopLevelMessages())
        assertFalse(ChannelChat(id = 2, isArchived = true).allowsTopLevelMessages())
        assertFalse(ChannelChat(id = 2, isAnnouncementChannel = true).allowsTopLevelMessages())
        assertTrue(ChannelChat(id = 2, isAnnouncementChannel = true, isChannelModerator = true).allowsTopLevelMessages())
        assertTrue(ChannelChat(id = 2, isAnnouncementChannel = true, hasChannelModerationRights = true).allowsTopLevelMessages())
    }

    @Test
    fun `a shared image is uploaded and appended after its text`() = runTest {
        val image = image("Holiday photo.jpeg")
        shareImage(image, "Caption")
        val fixture = Fixture(this, shares)
        try {
            fixture.awaitDraft("Caption\n\n![Holiday-photo.png](https://artemis.example/api/files/1)")

            assertEquals(listOf(Upload("Holiday-photo.png", "https://artemis.example/", "user:0")), fixture.uploads)
            assertEquals(emptyMap(), shares.state.value.entries)
            coVerify(exactly = 0) { fixture.createPost.createPost(any(), any(), any(), any(), any(), any()) }
        } finally { fixture.close() }
    }

    @Test
    fun `a shared pdf is uploaded and appended as a link`() = runTest {
        shareImage(image("Report final.png", PDF), "Notes")
        val fixture = Fixture(this, shares)
        try {
            fixture.awaitDraft("Notes\n\n[Report-final.pdf](https://artemis.example/api/files/1)")

            assertEquals(listOf(Upload("Report-final.pdf", "https://artemis.example/", "user:0")), fixture.uploads)
            assertEquals(emptyMap(), shares.state.value.entries)
            coVerify(exactly = 0) { fixture.createPost.createPost(any(), any(), any(), any(), any(), any()) }
        } finally { fixture.close() }
    }

    @Test
    fun `an image shared to the open conversation follows typed input`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            shareImage(image("a.png"))

            fixture.awaitDraft("Typed\n\n![a.png](https://artemis.example/api/files/1)")
        } finally { fixture.close() }
    }

    @Test
    fun `input typed during the upload is kept in front of the image`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.pauseUploads()
            shareImage(image("a.png"))
            fixture.awaitUploads(1)
            fixture.storage.pauseWrites()
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            fixture.resumeUploads()
            runCurrent()
            fixture.storage.resumeWrites()

            fixture.awaitDraft("Typed\n\n![a.png](https://artemis.example/api/files/1)")
        } finally { fixture.close() }
    }

    @Test
    fun `a send during the upload does not bring the sent text back`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.pauseUploads()
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            shareImage(image("a.png"))
            fixture.awaitUploads(1)
            fixture.storage.pauseWrites()
            val send = fixture.viewModel.createPost()
            fixture.resumeUploads()
            runCurrent()
            fixture.storage.resumeWrites()

            fixture.awaitDraft("![a.png](https://artemis.example/api/files/1)")
            assertNull(send.await())
            coVerify(exactly = 1) { fixture.createPost.createPost(TOKEN, 1, 2, "Typed") }
        } finally { fixture.close() }
    }

    @Test
    fun `shares keep their order and an identical one during the upload is not lost`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.pauseUploads()
            val image = image("a.png")
            shareImage(image, "Same")
            fixture.awaitUploads(1)
            shareImage(image, "Same")
            share("Last")
            runCurrent()
            assertEquals("Same", fixture.storage.text(null))
            assertEquals(1, fixture.uploads.size)

            fixture.resumeUploads()

            fixture.awaitDraft(
                "Same\n\n![a.png](https://artemis.example/api/files/1)\n\n" +
                    "Same\n\n![a.png](https://artemis.example/api/files/2)\n\nLast"
            )
        } finally { fixture.close() }
    }

    @Test
    fun `an image that cannot be used is reported and does not stop the next share`() = runTest {
        val unusable = mapOf(
            image("fake.png", "<svg xmlns='http://www.w3.org/2000/svg'/>".toByteArray()) to "Unsupported file type selected.",
            image("empty.png", ByteArray(0)) to "Unsupported file type selected.",
            image("large.png", ByteArray(5 * 1024 * 1024 + 1)) to "The file size exceeds the limit of 5MB.",
            unreadableImage(SecurityException("no permission")) to UPLOAD_FAILED,
            unreadableImage(IOException("gone")) to UPLOAD_FAILED
        )
        unusable.entries.forEachIndexed { index, (image, message) ->
            val fixture = Fixture(this, shares)
            try {
                shareImage(image)
                shareImage(image("next.png"))

                fixture.awaitDraft("![next.png](https://artemis.example/api/files/1)")
                assertEquals(message, ShadowToast.getTextOfLatestToast(), "case $index")
                assertEquals(1, fixture.uploads.size)
            } finally { fixture.close() }
        }
    }

    @Test
    fun `a failed upload is reported and leaves the draft`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            fixture.isUploadFailing = true
            shareImage(image("a.png"))

            fixture.awaitToast(UPLOAD_FAILED)
            assertEquals("Typed", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `an image is not cut when the draft is full`() = runTest {
        val draft = "a".repeat(4990)
        val fixture = Fixture(this, shares)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue(draft))
            shareImage(image("a.png"))

            fixture.awaitToast(UPLOAD_FAILED)
            assertEquals(draft, fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `an image is not uploaded when the account changes while it is read`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            val read = CompletableDeferred<Unit>()
            val image = "content://other.app/slow".toUri()
            shadowOf(RuntimeEnvironment.getApplication().contentResolver).registerInputStreamSupplier(image) {
                fixture.signIn("other")
                read.complete(Unit)
                ByteArrayInputStream(PNG)
            }
            shareImage(image)
            fixture.await { read.isCompleted }
            share("Next")
            fixture.await { shares.state.value.entries.isEmpty() }

            assertEquals(emptyList(), fixture.uploads)
            assertEquals("", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `an image is not appended when the account changes during the upload`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.pauseUploads()
            shareImage(image("a.png"))
            fixture.awaitUploads(1)
            fixture.signIn("other")
            fixture.resumeUploads()
            runCurrent()

            assertEquals("", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `an image is not uploaded to a conversation without new messages`() = runTest {
        shareImage(image("a.png"), "Caption")
        val fixture = Fixture(this, shares, conversation = ChannelChat(id = 2, isArchived = true))
        try {
            assertEquals(emptyMap(), shares.state.value.entries)
            assertEquals(emptyList(), fixture.uploads)
            assertEquals("", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `an image shared while a thread is open goes to the top-level draft`() = runTest {
        val fixture = Fixture(this, shares, initialPostId = StandalonePostId.ServerSideId(42))
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Thread reply"))
            shareImage(image("a.png"))

            fixture.awaitDraft("![a.png](https://artemis.example/api/files/1)")
            assertEquals("Thread reply", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `a share behind the one that finishes when the conversation is closed stays in the queue`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.storage.pauseWrites()
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            fixture.viewModel.createPost()
            share("First")
            runCurrent()
            val image = image("a.png")
            shareImage(image)

            fixture.disposeViewModel()
            fixture.storage.resumeWrites()
            runCurrent()

            assertEquals(listOf(image), shares.state.value.entries[shareKey]?.map { it.files.single() })
            assertEquals("First", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `a share is dropped when the conversation is archived during the upload before`() = runTest {
        val fixture = Fixture(this, shares, conversation = ChannelChat(id = 2))
        try {
            fixture.pauseUploads()
            shareImage(image("a.png"))
            fixture.awaitUploads(1)
            shareImage(image("b.png"), "Caption")
            fixture.conversation = ChannelChat(id = 2, isArchived = true)
            fixture.viewModel.onRequestReload()
            runCurrent()
            fixture.resumeUploads()

            fixture.await { shares.state.value.entries.isEmpty() && fixture.storage.text(null).isNotEmpty() }
            assertEquals("![a.png](https://artemis.example/api/files/1)", fixture.storage.text(null))
            assertEquals(1, fixture.uploads.size)
        } finally { fixture.close() }
    }

    @Test
    fun `several shared files are uploaded one after another in their order`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.pauseUploads()
            shareFiles(listOf(image("a.png"), image("b.pdf", PDF), image("c.png")), "Caption")
            fixture.awaitUploads(1)
            // The next file waits for the upload before.
            Thread.sleep(100)
            fixture.await { true }
            assertEquals(1, fixture.uploads.size)
            fixture.resumeUploads()

            fixture.awaitDraft("Caption\n\n${link(1)}\n\n${link(2, "b.pdf")}\n\n${link(3, "c.png")}")
            assertEquals(listOf("a.png", "b.pdf", "c.png"), fixture.uploads.map { it.fileName })
            assertNull(ShadowToast.getLatestToast())
        } finally { fixture.close() }
    }

    @Test
    fun `a file that cannot be used does not stop the next file of the share`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            shareFiles(listOf(image("fake.png", "<svg/>".toByteArray()), image("a.png")))

            fixture.awaitDraft(link(1))
            fixture.awaitToast("1 of 2 files could not be added. Unsupported file type selected.")
        } finally { fixture.close() }
    }

    @Test
    fun `a file whose uri cannot be opened fails alone`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            shareFiles(listOf(image("a.png"), unreadableImage(SecurityException("no permission")), image("b.png")))

            fixture.awaitDraft("${link(1)}\n\n${link(2, "b.png")}")
            fixture.awaitToast("1 of 3 files could not be added. $UPLOAD_FAILED")
        } finally { fixture.close() }
    }

    @Test
    fun `a logout while the summary waits for the main thread shows nothing`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            // Reading the text of the summary queues a logout on the main thread, so that it runs after the conversation
            // took the failure and before the summary is shown.
            fixture.onResourcesRead = {
                fixture.onResourcesRead = null
                launch(Dispatchers.Main) { fixture.signOut() }
            }
            shareFiles(listOf(image("a.png"), unreadableImage(SecurityException("no permission"))))
            fixture.await { !fixture.isSignedIn }
            fixture.settle(shares, shareKey)

            assertEquals(link(1), fixture.storage.text(null))
            assertNull(ShadowToast.getLatestToast())
        } finally { fixture.close() }
    }

    @Test
    fun `failed files of a multi-share are reported once with their count`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            shareFiles(
                listOf(image("fake.png", "<svg/>".toByteArray()), image("large.png", ByteArray(5 * 1024 * 1024 + 1)), image("a.png"), image("b.png"))
            )

            fixture.awaitDraft("${link(1)}\n\n${link(2, "b.png")}")
            fixture.awaitToast("2 of 4 files could not be added.")
            assertEquals(1, ShadowToast.shownToastCount())
        } finally { fixture.close() }
    }

    @Test
    fun `a multi-share whose files all fail for one reason names it`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            shareFiles(listOf(image("large.png", ByteArray(5 * 1024 * 1024 + 1)), image("larger.png", ByteArray(6 * 1024 * 1024))))

            fixture.awaitToast("2 of 2 files could not be added. The file size exceeds the limit of 5MB.")
            assertEquals(1, ShadowToast.shownToastCount())
            assertEquals("", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `a cut multi-share tells the user that only ten files were taken`() = runTest {
        // What the intake hands over for twelve shared files.
        val files = (1..12).map { image("$it.png") }
        val fixture = Fixture(this, shares)
        try {
            shareFiles(files)

            fixture.awaitToast("Only the first 10 files were taken.")
            assertEquals((1..10).map { "$it.png" }, fixture.uploads.map { it.fileName })
            assertEquals(1, ShadowToast.shownToastCount())
        } finally { fixture.close() }

        val withFailure = Fixture(this, shares)
        try {
            shareFiles(listOf(image("fake.png", "<svg/>".toByteArray())) + files.drop(1))

            withFailure.awaitToast("1 of 10 files could not be added. Unsupported file type selected. Only the first 10 files were taken.")
        } finally { withFailure.close() }
    }

    @Test
    fun `the rest of a multi-share is skipped and reported once a file does not fit`() = runTest {
        // Room for the first link and its empty line, not for the second.
        val draft = "a".repeat(PendingConversationShares.MAX_TEXT_LENGTH - 2 * (link(1).length + 2) + 1)
        val fixture = Fixture(this, shares)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue(draft))
            shareFiles(listOf(image("a.png"), image("b.png"), image("c.png")))

            fixture.awaitToast("2 of 3 files could not be added. The draft is full.")
            assertEquals(draft + "\n\n" + link(1), fixture.storage.text(null))
            // The second was uploaded before it did not fit, the third is not uploaded in vain.
            assertEquals(listOf("a.png", "b.png"), fixture.uploads.map { it.fileName })
        } finally { fixture.close() }
    }

    @Test
    fun `the rest of a multi-share is skipped when the channel is archived on the server`() = runTest {
        val fixture = Fixture(this, shares, conversation = ChannelChat(id = 2))
        try {
            fixture.pauseUploads()
            shareFiles(listOf(image("a.png"), image("b.png"), image("c.png")))
            fixture.awaitUploads(1)
            // Without a reload, only the server knows.
            fixture.conversation = ChannelChat(id = 2, isArchived = true)
            fixture.resumeUploads()

            fixture.awaitToast("2 of 3 files could not be added. You can no longer post in this conversation.")
            assertEquals(link(1), fixture.storage.text(null))
            assertEquals(1, fixture.uploads.size)
        } finally { fixture.close() }
    }

    @Test
    fun `the rest of a multi-share is skipped with the upload failure text when the permission cannot be fetched`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.pauseUploads()
            shareFiles(listOf(image("a.png"), image("b.png"), image("c.png")))
            fixture.awaitUploads(1)
            fixture.onFetch = { NetworkResponse.Failure(IOException("offline")) }
            fixture.resumeUploads()

            fixture.awaitToast("2 of 3 files could not be added. $UPLOAD_FAILED")
            assertEquals(link(1), fixture.storage.text(null))
            assertEquals(1, fixture.uploads.size)
        } finally { fixture.close() }
    }

    @Test
    fun `the rest of a multi-share is not uploaded when the account changes, and nothing is shown`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.pauseUploads()
            shareFiles(listOf(image("a.png"), image("b.png"), image("c.png")))
            fixture.awaitUploads(1)
            fixture.signIn("other")
            fixture.resumeUploads()
            fixture.settle(shares, shareKey)

            assertEquals(1, fixture.uploads.size)
            assertEquals("", fixture.storage.text(null))
            assertNull(ShadowToast.getLatestToast())
        } finally { fixture.close() }
    }

    @Test
    fun `a taken share is dropped after a logout even if the same account signs in again`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.pauseUploads()
            shareFiles(listOf(image("a.png"), image("b.png")))
            fixture.awaitUploads(1)
            fixture.signOut()
            shares.clear()
            fixture.signIn("user")
            fixture.resumeUploads()
            fixture.settle(shares, shareKey)

            assertEquals(1, fixture.uploads.size)
            assertEquals("", fixture.storage.text(null))
            assertNull(ShadowToast.getLatestToast())
        } finally { fixture.close() }
    }

    @Test
    fun `a share of an ended session is not taken after the same account signed in again`() = runTest {
        share("Shared")
        shareImage(image("a.png"))
        val fixture = Fixture(this, shares, isSecondLogin = true)
        try {
            fixture.await { true }

            assertEquals("", fixture.storage.text(null))
            assertEquals(emptyList(), fixture.uploads)
        } finally { fixture.close() }
    }

    @Test
    fun `renewing the login keeps the shares, and the next upload uses the new credentials`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.pauseUploads()
            shareFiles(listOf(image("a.png"), image("b.png")))
            share("Next")
            fixture.awaitUploads(1)
            fixture.renewLogin()
            fixture.resumeUploads()

            fixture.awaitDraft("${link(1)}\n\n${link(2, "b.png")}\n\nNext")
            assertEquals(listOf("user:0", "user:1"), fixture.uploads.map { it.authToken })
            assertNull(ShadowToast.getLatestToast())
        } finally { fixture.close() }
    }

    @Test
    fun `a read that fails after a logout uploads nothing more and shows nothing`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            val failing = "content://other.app/failing".toUri()
            shadowOf(RuntimeEnvironment.getApplication().contentResolver).registerInputStreamSupplier(failing) {
                fixture.signOut()
                throw IOException("gone")
            }
            shareFiles(listOf(failing, image("a.png")))
            fixture.settle(shares, shareKey)

            assertEquals(emptyList(), fixture.uploads)
            assertEquals("", fixture.storage.text(null))
            assertNull(ShadowToast.getLatestToast())
        } finally { fixture.close() }
    }

    @Test
    fun `a permission fetch that fails after a logout uploads nothing more and shows nothing`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.onFetch = {
                fixture.onFetch = null
                fixture.signOut()
                NetworkResponse.Failure(IOException("offline"))
            }
            shareFiles(listOf(image("a.png"), image("b.png")))
            fixture.settle(shares, shareKey)

            assertEquals(emptyList(), fixture.uploads)
            assertEquals("", fixture.storage.text(null))
            assertNull(ShadowToast.getLatestToast())
        } finally { fixture.close() }
    }

    @Test
    fun `cancelling between two files keeps the next queued share`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            val isReading = CountDownLatch(1)
            val release = CountDownLatch(1)
            val slow = "content://other.app/slow".toUri()
            shadowOf(RuntimeEnvironment.getApplication().contentResolver).registerInputStreamSupplier(slow) {
                isReading.countDown()
                release.await(10, TimeUnit.SECONDS)
                ByteArrayInputStream(PNG)
            }
            shareFiles(listOf(image("a.png"), slow))
            share("Next")
            fixture.await { isReading.count == 0L }
            fixture.awaitDraft(link(1))

            fixture.disposeViewModel()
            release.countDown()
            Thread.sleep(100)
            fixture.await { true }

            assertEquals(1, fixture.uploads.size)
            assertEquals(link(1), fixture.storage.text(null))
            assertEquals(listOf("Next"), shares.state.value.entries[shareKey]?.map { it.text })
        } finally { fixture.close() }
    }

    @Test
    fun `cancelling during the append of an uploaded file still appends it`() = runTest {
        val fixture = Fixture(this, shares)
        try {
            fixture.storage.pauseWrites()
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Typed"))
            shareImage(image("a.png"))
            fixture.awaitUploads(1)

            fixture.disposeViewModel()
            fixture.storage.resumeWrites()

            fixture.awaitDraft("Typed\n\n${link(1)}")
        } finally { fixture.close() }
    }

    @Test
    fun `a shared exercise url becomes the reference the picker inserts`() = runTest {
        val fixture = referenceFixture()
        try {
            for (exerciseId in 11..15) share("$SERVER/courses/1/exercises/$exerciseId")
            runCurrent()

            assertEquals(
                listOf(
                    "[file-upload]Upload(/courses/1/exercises/11)[/file-upload]",
                    "[modeling]Model(/courses/1/exercises/12)[/modeling]",
                    "[programming]Code(/courses/1/exercises/13)[/programming]",
                    "[quiz]Quiz(/courses/1/exercises/14)[/quiz]",
                    "[text]Essay(/courses/1/exercises/15)[/text]"
                ).joinToString("\n\n"),
                fixture.storage.text(null)
            )
        } finally { fixture.close() }
    }

    @Test
    fun `shared lecture, faq and channel urls become their references`() = runTest {
        val fixture = referenceFixture()
        try {
            share("$SERVER/courses/1/lectures/7")
            share("$SERVER/courses/1/faq?faqId=3")
            share("$SERVER/courses/1/communication?conversationId=9")
            share("$SERVER/courses/1/messages?conversationId=9")
            runCurrent()

            assertEquals(
                listOf(
                    "[lecture]Intro(/courses/1/lectures/7)[/lecture]",
                    "[faq]How?(/courses/1/faq?faqId=3)[/faq]",
                    "[channel]general(9)[/channel]",
                    "[channel]general(9)[/channel]"
                ).joinToString("\n\n"),
                fixture.storage.text(null)
            )
        } finally { fixture.close() }
    }

    @Test
    fun `a url of an unknown exercise type, a disabled faq or a non-channel stays a url`() = runTest {
        val fixture = referenceFixture(course = loadedCourse(faqEnabled = false))
        try {
            val urls = listOf(
                "$SERVER/courses/1/exercises/16",
                "$SERVER/courses/1/faq?faqId=3",
                "$SERVER/courses/1/messages?conversationId=2",
                "$SERVER/courses/1/messages?conversationId=4"
            )
            urls.forEach { share(it) }
            runCurrent()

            assertEquals(urls.joinToString("\n\n"), fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `a url of an exercise the course does not list stays a url`() = runTest {
        val fixture = referenceFixture()
        try {
            val urls = listOf(
                "$SERVER/courses/1/exercises/99",
                "$SERVER/courses/1/lectures/8",
                "$SERVER/courses/1/faq?faqId=5",
                "$SERVER/courses/1/communication?conversationId=10"
            )
            urls.forEach { share(it) }
            runCurrent()

            assertEquals(urls.joinToString("\n\n"), fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `a url of another course stays a url`() = runTest {
        val fixture = referenceFixture()
        try {
            share("$SERVER/courses/5/exercises/11")
            runCurrent()

            assertEquals("$SERVER/courses/5/exercises/11", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `an exercise url resolves while the faqs and the conversation list are still loading`() = runTest {
        val fixture = referenceFixture(faqs = flow { awaitCancellation() })
        try {
            fixture.pauseConversationList()
            share("$SERVER/courses/1/exercises/13")
            runCurrent()

            assertEquals("[programming]Code(/courses/1/exercises/13)[/programming]", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `a url stays a url when its source fails or does not load within five seconds`() = runTest {
        val failing = referenceFixture(faqs = flowOf(DataState.Failure(RuntimeException("500"))))
        try {
            share("$SERVER/courses/1/faq?faqId=3")
            runCurrent()

            assertEquals("$SERVER/courses/1/faq?faqId=3", failing.storage.text(null))
        } finally { failing.close() }

        val loading = referenceFixture(course = CompletableDeferred())
        try {
            share("$SERVER/courses/1/exercises/13")
            runCurrent()
            advanceTimeBy(4_999)
            runCurrent()
            assertEquals("", loading.storage.text(null))

            advanceTimeBy(2)
            runCurrent()
            assertEquals("$SERVER/courses/1/exercises/13", loading.storage.text(null))
        } finally { loading.close() }
    }

    @Test
    fun `cancelling during the resolution keeps the url in the draft and the next share in the queue`() = runTest {
        val fixture = referenceFixture(course = CompletableDeferred())
        try {
            share("$SERVER/courses/1/exercises/13")
            share("Next")
            runCurrent()
            assertEquals("", fixture.storage.text(null))

            fixture.disposeViewModel()
            runCurrent()

            assertEquals("$SERVER/courses/1/exercises/13", fixture.storage.text(null))
            assertEquals(listOf("Next"), shares.state.value.entries[shareKey]?.map { it.text })
        } finally { fixture.close() }
    }

    @Test
    fun `a reference that does not fit the draft falls back to the url`() = runTest {
        val fixture = referenceFixture()
        try {
            val url = "$SERVER/courses/1/exercises/13"
            // Room for the url, not for the longer reference.
            val draft = "a".repeat(PendingConversationShares.MAX_TEXT_LENGTH - 2 - url.length)
            fixture.viewModel.updateInitialReplyText(TextFieldValue(draft))
            share(url)
            runCurrent()

            assertEquals(draft + "\n\n" + url, fixture.storage.text(null))
        } finally { fixture.close() }
    }

    /**
     * Course 1 with an exercise of every type, a lecture, an FAQ and, next to the conversation, the channel 9 and the
     * group chat 4.
     */
    private fun TestScope.referenceFixture(
        course: CompletableDeferred<NetworkResponse<Course>> = loadedCourse(),
        faqs: Flow<DataState<List<Faq>>> = flowOf(DataState.Success(listOf(Faq(3, "How?", "Like this.", emptyList(), FaqState.ACCEPTED))))
    ) = Fixture(
        this,
        shares,
        course = course,
        faqs = faqs,
        otherConversations = listOf(ChannelChat(id = 9, name = "general"), GroupChat(id = 4))
    )

    private fun loadedCourse(faqEnabled: Boolean = true) = CompletableDeferred<NetworkResponse<Course>>(
        NetworkResponse.Response(
            Course(
                id = 1,
                faqEnabled = faqEnabled,
                exercises = listOf(
                    FileUploadExercise(id = 11, title = "Upload"),
                    ModelingExercise(id = 12, title = "Model"),
                    ProgrammingExercise(id = 13, title = "Code"),
                    QuizExercise(id = 14, title = "Quiz"),
                    TextExercise(id = 15, title = "Essay"),
                    UnknownExercise(id = 16, title = "Unknown")
                ),
                lectures = listOf(Lecture(id = 7, title = "Intro"))
            )
        )
    )

    private fun shareImage(image: Uri, text: String = "") = shareFiles(listOf(image), text)

    private fun shareFiles(files: List<Uri>, text: String = "") {
        shares.add(shareKey, text, TOKEN, files)
    }

    private fun link(number: Int, name: String = "a.png") =
        if (name.endsWith(".pdf")) "[$name](https://artemis.example/api/files/$number)" else "![$name](https://artemis.example/api/files/$number)"

    /**
     * An image that another app offers under [name].
     */
    private fun image(name: String, bytes: ByteArray = PNG): Uri {
        val uri = Uri.Builder().scheme("content").authority("other.app").appendPath(name).build()
        shadowOf(RuntimeEnvironment.getApplication().contentResolver)
            .registerInputStreamSupplier(uri) { ByteArrayInputStream(bytes) }
        return uri
    }

    private fun unreadableImage(failure: Exception): Uri {
        val uri = "content://other.app/${failure.javaClass.simpleName}".toUri()
        shadowOf(RuntimeEnvironment.getApplication().contentResolver).registerInputStreamSupplier(uri) { throw failure }
        return uri
    }

    private data class Upload(val fileName: String, val serverUrl: String, val authToken: String)

    private companion object {
        const val SERVER = "https://artemis.example"

        /**
         * The session of the first login of a [Fixture].
         */
        val TOKEN = SessionToken("https://artemis.example/", "user", 1)

        const val UPLOAD_FAILED = "There has been a problem with the file upload."

        /**
         * A picture of one pixel.
         */
        val PNG: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg=="
        )

        val PDF: ByteArray = "%PDF-1.4\n%%EOF\n".toByteArray()
    }

    private class DraftStorage : ReplyTextStorageService {
        private val values = MutableStateFlow<Map<Long?, StoredReplyDraft>>(emptyMap())
        private var writeGate: CompletableDeferred<Unit>? = null

        fun pauseWrites() {
            writeGate = CompletableDeferred()
        }

        fun resumeWrites() {
            writeGate?.complete(Unit)
        }

        fun text(postId: Long?) = values.value[postId]?.text.orEmpty()

        override suspend fun getStoredReplyText(serverHost: String, courseId: Long, conversationId: Long, postId: Long?) = text(postId)

        override fun observeStoredReplyDraft(serverHost: String, courseId: Long, conversationId: Long, postId: Long?) =
            values.map { it[postId] ?: StoredReplyDraft("") }

        override suspend fun updateStoredReplyText(
            token: SessionToken,
            serverHost: String,
            courseId: Long,
            conversationId: Long,
            postId: Long?,
            text: String
        ): Boolean =
            updateStoredReplyDraft(token, serverHost, courseId, conversationId, postId, StoredReplyDraft(text, UUID.randomUUID().toString()))

        override suspend fun updateStoredReplyDraft(
            token: SessionToken,
            serverHost: String,
            courseId: Long,
            conversationId: Long,
            postId: Long?,
            draft: StoredReplyDraft
        ): Boolean {
            writeGate?.await()
            values.value = values.value + (postId to draft)
            return true
        }

        override suspend fun clearStoredReplyDraftAfterSend(
            token: SessionToken,
            serverHost: String,
            courseId: Long,
            conversationId: Long,
            postId: Long?,
            sentDraft: StoredReplyDraft
        ): StoredReplyDraft {
            val current = values.value[postId] ?: StoredReplyDraft("")
            if (current == sentDraft) updateStoredReplyText(token, serverHost, courseId, conversationId, postId, "")
            return values.value[postId] ?: StoredReplyDraft("")
        }
    }

    /**
     * @param conversation the conversation that the server returns, null if it cannot be loaded.
     * @param isSecondLogin whether the account signed out and in again before, so that its session is not [TOKEN].
     */
    private class Fixture(
        private val scope: TestScope,
        shares: PendingConversationShares,
        var conversation: Conversation? = OneToOneChat(id = 2, members = emptyList()),
        initialPostId: StandalonePostId? = null,
        isSecondLogin: Boolean = false,
        course: CompletableDeferred<NetworkResponse<Course>>? = null,
        faqs: Flow<DataState<List<Faq>>>? = null,
        otherConversations: List<Conversation> = emptyList()
    ) {
        val storage = DraftStorage()
        private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))

        // Like CreatePostServiceImpl, posts are only accepted for the current session.
        val createPost = mockk<CreatePostService>(relaxed = true) {
            coEvery { createPost(any(), any(), any(), any(), any(), any()) } answers { sessions.gate.isCurrent(firstArg()) }
        }
        val uploads = CopyOnWriteArrayList<Upload>()

        /**
         * Answers the next fetch of the conversations instead of the server if it returns a response.
         */
        var onFetch: (() -> NetworkResponse<List<Conversation>>?)? = null
        var isUploadFailing = false

        /**
         * Runs whenever the conversation reads a text of the app, before it is answered.
         */
        var onResourcesRead: (() -> Unit)? = null

        val isSignedIn: Boolean get() = sessions.gate.currentSnapshot() != null

        private var uploadGate: CompletableDeferred<Unit>? = null
        private var conversationListGate: CompletableDeferred<Unit>? = null
        val viewModel: ConversationViewModel

        init {
            val dispatcher = StandardTestDispatcher(scope.testScheduler)
            Dispatchers.setMain(dispatcher)
            signIn("user")
            check(sessions.gate.currentSnapshot()?.token == TOKEN)
            if (isSecondLogin) {
                signOut()
                signIn("user")
            }
            viewModel = ConversationViewModel(
                courseId = 1,
                conversationId = 2,
                initialPostId = initialPostId,
                websocketProvider = mockk<WebsocketProvider>(relaxed = true) {
                    every { connectionState } returns emptyFlow()
                    every { isConnected } returns flowOf(false)
                },
                metisModificationService = mockk(relaxed = true) {
                    coEvery { uploadFileOrImage(any(), any(), any(), any(), any()) } coAnswers {
                        uploads += Upload(arg(2), arg(3), arg(4))
                        val number = uploads.size
                        uploadGate?.await()
                        if (isUploadFailing) {
                            NetworkResponse.Failure(RuntimeException("500"))
                        } else {
                            NetworkResponse.Response(FileUploadResponse("/api/files/$number"))
                        }
                    }
                },
                metisStorageService = mockk<MetisStorageService>(relaxed = true) {
                    every { getLatestKnownPost(any(), any(), any()) } returns flowOf(null)
                },
                savedPostService = mockk(relaxed = true),
                serverConfigurationService = mockk<ServerConfigurationService> {
                    every { serverUrl } returns flowOf("https://artemis.example/")
                    every { host } returns flowOf("artemis.example")
                },
                accountService = mockk<AccountService> {
                    every { authenticationData } returns sessions.gate.sessions.map { session ->
                        if (session == null) {
                            AccountService.AuthenticationData.NotLoggedIn
                        } else {
                            AccountService.AuthenticationData.LoggedIn(session.authToken, session.token.loginName)
                        }
                    }
                },
                networkStatusProvider = NetworkStatusProviderStub(),
                conversationService = mockk<ConversationService>(relaxed = true) {
                    coEvery { getConversations(any(), any(), any()) } coAnswers {
                        conversationListGate?.await()
                        onFetch?.invoke()?.let { return@coAnswers it }
                        this@Fixture.conversation?.let { NetworkResponse.Response(listOf(it) + otherConversations) }
                            ?: NetworkResponse.Failure(RuntimeException("403 Forbidden"))
                    }
                },
                replyTextStorageService = storage,
                courseService = mockk(relaxed = true) {
                    if (course == null) {
                        every { onArtemisContextChanged } returns emptyFlow()
                    } else {
                        every { onArtemisContextChanged } returns flowOf(
                            ArtemisContextImpl.LoggedIn("https://artemis.example/", "user:0", "user")
                        )
                        coEvery { getCourseWithContent(1) } coAnswers { course.await() }
                    }
                },
                createPostService = createPost,
                faqRepository = mockk(relaxed = true) {
                    if (faqs != null) every { getFaqs() } returns faqs
                },
                accountDataService = mockk(relaxed = true) { every { onArtemisContextChanged } returns emptyFlow() },
                metisService = mockk(relaxed = true) {
                    coEvery { getPosts(any(), any(), any(), any(), any()) } returns NetworkResponse.Response(emptyList())
                },
                sessionGate = sessions.gate,
                pendingConversationShares = shares,
                applicationContext = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
                    override fun getResources(): Resources {
                        onResourcesRead?.invoke()
                        return super.getResources()
                    }
                },
                coroutineContext = dispatcher
            )
            scope.runCurrent()
        }

        /**
         * Starts a session of [loginName], after ending the current one. Called from any thread.
         */
        fun signIn(loginName: String) {
            runBlocking {
                sessions.logout()
                sessions.loginRenewable(loginName)
            }
        }

        fun signOut() = runBlocking { sessions.logout() }

        fun renewLogin() {
            runBlocking { sessions.renew() }
        }

        fun pauseUploads() {
            uploadGate = CompletableDeferred()
        }

        fun resumeUploads() {
            uploadGate?.complete(Unit)
        }

        /**
         * Holds back the answers of the server to every later fetch of the conversations, e.g. of the conversation list
         * that references are resolved from.
         */
        fun pauseConversationList() {
            conversationListGate = CompletableDeferred()
        }

        /**
         * Images are read on Dispatchers.IO, which the test scheduler does not control.
         */
        fun await(condition: () -> Boolean) {
            val deadline = System.nanoTime() + 10_000_000_000
            while (true) {
                scope.runCurrent()
                ShadowLooper.idleMainLooper()
                if (condition()) return
                check(System.nanoTime() < deadline) { "Timeout, draft: ${storage.text(null)}, uploads: $uploads" }
                Thread.sleep(5)
            }
        }

        fun awaitUploads(count: Int) = await { uploads.size == count }

        fun awaitDraft(text: String) = await { storage.text(null) == text }

        fun awaitToast(text: String) = await { ShadowToast.getTextOfLatestToast() == text }

        /**
         * Waits until the conversation took everything shared before and the session has ended, then shares text of the ended session and
         * waits until it was taken as well, so that everything before has ended.
         */
        fun settle(shares: PendingConversationShares, key: PendingConversationShares.Key) {
            await { shares.state.value.entries.isEmpty() && sessions.gate.currentSnapshot()?.token != TOKEN }
            shares.add(key, "Next", TOKEN)
            await { shares.state.value.entries.isEmpty() }
        }

        fun disposeViewModel() {
            viewModel.forwardMessageUseCase.viewModelScope.cancel()
            viewModel.viewModelScope.cancel()
        }

        fun close() {
            disposeViewModel()
            Dispatchers.resetMain()
        }
    }
}
