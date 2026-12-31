package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider.WebsocketData
import de.tum.informatics.www1.artemis.native_app.feature.iris.FakeIrisService
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisUserSession
import de.tum.informatics.www1.artemis.native_app.feature.iris.chat.IrisChatState.Delivery
import de.tum.informatics.www1.artemis.native_app.feature.iris.citation.IrisCitedText
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisCitationSource
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisFrame
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessageRequest
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisRunState
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSender
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSession
import io.ktor.http.HttpStatusCode
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class IrisChatViewModelTest {

    private val service = FakeIrisService()
    private val savedState = SavedStateHandle()
    private val lecture = IrisContext(IrisChatMode.Lecture, 11, "Lorem")
    private var isSignedIn = true

    @Test
    fun `a delivered question empties the draft and waits for the answer`() = runTest {
        service.onSend = { request -> NetworkResponse.Response(request.asMessage(1)) }
        val viewModel = openChat()

        viewModel.ask("Lorem")

        assertEquals("", viewModel.draft)
        assertEquals(Delivery.Idle, viewModel.state.value.delivery)
        assertEquals(IrisRun.Waiting(1), viewModel.run)
        assertFalse(viewModel.state.value.canSend)

        receive(IrisFrame(message = answer(2), runId = "run"))
        assertEquals(listOf<Long?>(1, 2), viewModel.messageIds)
        assertEquals(IrisRun.None, viewModel.run)
        assertTrue(viewModel.state.value.canSend)
    }

    @Test
    fun `a second tap does not send the question twice`() = runTest {
        val answer = CompletableDeferred<NetworkResponse<IrisMessage>>()
        service.onSend = { answer.await() }
        val viewModel = openChat()

        viewModel.ask("Lorem")
        viewModel.send()
        runCurrent()

        assertEquals(1, service.sent.size)
        assertEquals("Lorem", viewModel.draft)
    }

    @Test
    fun `a question without confirmation stays in the draft and is only sent again on request`() = runTest {
        val viewModel = openChat()

        viewModel.ask("Lorem")

        assertEquals("Lorem", viewModel.draft)
        assertEquals(Delivery.Unconfirmed, viewModel.state.value.delivery)
        assertEquals(IrisRun.None, viewModel.run)
        assertEquals(1, service.sent.size)

        service.onSend = { request -> NetworkResponse.Response(request.asMessage(1)) }
        viewModel.send()
        runCurrent()
        assertEquals(2, service.sent.size)
        assertEquals(Delivery.Idle, viewModel.state.value.delivery)
    }

    @Test
    fun `a question that comes back over the websocket counts as delivered although its answer got lost`() = runTest {
        val viewModel = openChat()
        viewModel.ask("Lorem")

        receive(IrisFrame(message = service.sent.single().asMessage(1)))

        assertEquals("", viewModel.draft)
        assertEquals(Delivery.Idle, viewModel.state.value.delivery)
        assertEquals(IrisRun.Waiting(1), viewModel.run)
    }

    @Test
    fun `a failure after the question came back does not restore the draft`() = runTest {
        val answer = CompletableDeferred<NetworkResponse<IrisMessage>>()
        service.onSend = { answer.await() }
        val viewModel = openChat()
        viewModel.ask("Lorem")
        receive(IrisFrame(message = service.sent.single().asMessage(1)))

        answer.complete(FakeIrisService.offline())
        runCurrent()

        assertEquals(Delivery.Idle, viewModel.state.value.delivery)
        assertEquals(IrisRun.Waiting(1), viewModel.run)
        assertEquals("", viewModel.draft)
    }

    @Test
    fun `a refused question stays in the draft and says why`() = runTest {
        service.onSend = { FakeIrisService.refused(HttpStatusCode.TooManyRequests) }
        val viewModel = openChat()

        viewModel.ask("Lorem")

        assertEquals("Lorem", viewModel.draft)
        assertEquals(Delivery.Idle, viewModel.state.value.delivery)
        assertEquals(IrisChatNotice.RateLimited, viewModel.state.value.notice)
        assertEquals(IrisRun.None, viewModel.run)
    }

    @Test
    fun `an unconfirmed question is still unconfirmed after the app was closed`() = runTest {
        openChat().ask("Lorem")

        val reopened = openChat()

        assertEquals("Lorem", reopened.draft)
        assertEquals(Delivery.Unconfirmed, reopened.state.value.delivery)
    }

    @Test
    fun `the draft of another user is not shown`() = runTest {
        openChat(owner = "alice").ask("Lorem")

        val other = openChat(owner = "bob")

        assertEquals("", other.draft)
        assertEquals(Delivery.Idle, other.state.value.delivery)
    }

    @Test
    fun `a question passed to the chat is a draft and is not sent`() = runTest {
        val viewModel = openChat(draft = "Lorem")

        assertEquals("Lorem", viewModel.draft)
        assertTrue(service.sent.isEmpty())
    }

    @Test
    fun `an answer missed while disconnected is loaded after the new subscription`() = runTest {
        service.onSend = { request -> NetworkResponse.Response(request.asMessage(1)) }
        val viewModel = openChat()
        viewModel.ask("Lorem")
        service.onGetSession = { history(question(1), answer(2)) }

        service.frames.send(WebsocketData.Subscribe())
        runCurrent()

        assertEquals(listOf<Long?>(1, 2), viewModel.messageIds)
        assertEquals(IrisRun.None, viewModel.run)
    }

    @Test
    fun `an answer that never comes over the websocket is found by loading again`() = runTest {
        service.onSend = { request -> NetworkResponse.Response(request.asMessage(1)) }
        val viewModel = openChat()
        viewModel.ask("Lorem")
        service.onGetSession = { history(question(1), answer(2)) }

        advanceTimeBy(11.seconds)

        assertEquals(IrisRun.None, viewModel.run)
        val requests = service.calls.size
        advanceTimeBy(60.seconds)
        assertEquals(requests, service.calls.size)
    }

    @Test
    fun `the state is unknown after two minutes without a sign of life`() = runTest {
        service.onSend = { request -> NetworkResponse.Response(request.asMessage(1)) }
        val viewModel = openChat()
        viewModel.ask("Lorem")

        advanceTimeBy(100.seconds)
        receive(IrisFrame(runId = "run", runState = IrisRunState.Running))
        advanceTimeBy(60.seconds)
        assertIs<IrisRun.Waiting>(viewModel.run)

        advanceTimeBy(80.seconds)
        assertEquals(IrisRun.StatusUnknown, viewModel.run)
    }

    @Test
    fun `asking again after a failed run uses the same question`() = runTest {
        service.onSend = { request -> NetworkResponse.Response(request.asMessage(1)) }
        service.onResend = { NetworkResponse.Response(question(1)) }
        val viewModel = openChat()
        viewModel.ask("Lorem")
        receive(IrisFrame(runId = "run", runState = IrisRunState.Failed))
        assertEquals(IrisRun.Failed, viewModel.run)

        viewModel.retry()
        runCurrent()

        assertTrue("resend 1" in service.calls)
        assertEquals(1, service.sent.size)
        assertEquals(IrisRun.Waiting(1), viewModel.run)
    }

    @Test
    fun `asking again is a new question if Iris had begun to answer`() = runTest {
        service.onGetSession = { history(question(1), answer(2, isFinal = false)) }
        val viewModel = openChat()
        receive(IrisFrame(runId = "run", runState = IrisRunState.Failed))

        viewModel.retry()
        runCurrent()

        assertFalse(service.calls.any { it.startsWith("resend") })
        assertEquals("Q1", viewModel.draft)
    }

    @Test
    fun `nothing is shown that arrives after signing out`() = runTest {
        val answer = CompletableDeferred<NetworkResponse<IrisMessage>>()
        service.onSend = { answer.await() }
        val viewModel = openChat()
        viewModel.ask("Lorem")

        isSignedIn = false
        answer.complete(NetworkResponse.Response(question(1)))
        receive(IrisFrame(message = answer(2)))

        assertTrue(viewModel.messageIds.isEmpty())
    }

    @Test
    fun `a chat that cannot be loaded can be loaded again`() = runTest {
        service.onGetSession = { FakeIrisService.offline() }
        val viewModel = openChat()
        assertFalse(viewModel.state.value.conversation.isLoaded)
        assertFalse(viewModel.state.value.canSend)
        // The screen tells a missing connection from an answer of the server by the exception
        assertIs<IOException>(viewModel.state.value.loadFailure)

        service.onGetSession = { history(question(1), answer(2)) }
        viewModel.reload()
        runCurrent()

        assertTrue(viewModel.state.value.conversation.isLoaded)
        assertNull(viewModel.state.value.loadFailure)
    }

    @Test
    fun `asking in a new chat takes the question along`() = runTest {
        service.onGetSession = { history(question(1)) }
        val viewModel = openChat()

        viewModel.askInNewChat()
        runCurrent()

        assertEquals(IrisChatEvent.OpenChat(sessionId = 9, draft = "Q1"), viewModel.events.first())
        assertTrue(service.sent.isEmpty())
    }

    @Test
    fun `a chat that cannot be deleted stays open and says so`() = runTest {
        service.onDelete = { FakeIrisService.offline() }
        val viewModel = openChat()

        viewModel.delete()
        runCurrent()
        assertEquals(IrisChatNotice.NotDeleted, viewModel.state.value.notice)

        service.onDelete = { NetworkResponse.Response(Unit) }
        viewModel.delete()
        assertEquals(IrisChatEvent.Deleted, viewModel.events.first())
    }

    @Test
    fun `the selected context goes with the next question and then belongs to the chat`() = runTest {
        service.onSend = { request -> NetworkResponse.Response(request.asMessage(1)) }
        val viewModel = openChat()

        viewModel.selectContext(lecture)
        assertEquals(lecture, viewModel.state.value.displayedContext)
        viewModel.ask("Lorem")

        assertEquals(IrisMessageRequest.PendingContext(IrisChatMode.Lecture, 11), service.sent.single().pendingContext)
        assertNull(viewModel.state.value.nextContext)
        assertEquals(lecture, viewModel.state.value.displayedContext)

        receive(IrisFrame(message = answer(2)))
        viewModel.ask("Ipsum")
        assertNull(service.sent.last().pendingContext)
    }

    @Test
    fun `removing the context asks about the whole course`() = runTest {
        service.onGetSession = {
            NetworkResponse.Response(IrisSession(id = 1, mode = IrisChatMode.Lecture, entityId = 11))
        }
        val viewModel = openChat()

        viewModel.selectContext(null)

        assertNull(viewModel.state.value.displayedContext)
        assertEquals(IrisChatMode.Course, viewModel.state.value.nextContext?.mode)
        viewModel.selectContext(lecture)
        assertNull(viewModel.state.value.nextContext)
    }

    @Test
    fun `the context stays selected after a lost answer and after the app was closed`() = runTest {
        val viewModel = openChat()
        viewModel.selectContext(lecture)
        viewModel.ask("Lorem")
        assertEquals(lecture, viewModel.state.value.nextContext)

        val restored = openChat()
        assertEquals(lecture, restored.state.value.displayedContext)

        receive(IrisFrame(message = service.sent.single().asMessage(1)))
        assertEquals(lecture, viewModel.state.value.displayedContext)
    }

    @Test
    fun `the version of the slides is only requested for a page that depends on it`() = runTest {
        service.onGetVersion = { NetworkResponse.Response(5) }
        val viewModel = openChat()
        val source = IrisCitationSource(entityId = 42, lectureId = 7, courseId = 3)
        suspend fun open(marker: String) =
            viewModel.destination(IrisCitedText.parse(marker).groups.single().single(), source) as IrisDestination.LectureUnit

        assertEquals(2, open("[cite:L:42:2:::A:S:va5]").page)
        assertNull(open("[cite:L:42:2:::A:S:va4]").page)
        assertEquals(2, open("[cite:L:42:2:::A:S]").page)
        assertEquals(2, service.calls.count { it == "version 42" })
    }

    @Test
    fun `a rating is only shown once the server has it`() = runTest {
        service.onGetSession = { history(question(1), answer(2)) }
        val viewModel = openChat()

        viewModel.rate(messageId = 2, isHelpful = true)
        runCurrent()
        assertNull(viewModel.state.value.conversation.messages.last().helpful)
        assertEquals(IrisChatNotice.NotRated, viewModel.state.value.notice)

        service.onRate = { NetworkResponse.Response(answer(2).copy(helpful = it)) }
        viewModel.rate(messageId = 2, isHelpful = true)
        runCurrent()
        assertEquals(true, viewModel.state.value.conversation.messages.last().helpful)
    }

    @Test
    fun `a question passed to a chat that is already in use is added to its draft`() = runTest {
        val viewModel = openChat()

        viewModel.offerDraft("Lorem")
        runCurrent()
        assertEquals("Lorem", viewModel.draft)

        viewModel.offerDraft("Ipsum")
        runCurrent()
        assertEquals("Lorem\nIpsum", viewModel.draft)
    }

    @Test
    fun `a question that arrives late does not delete what was written since`() = runTest {
        val viewModel = openChat()
        viewModel.ask("Lorem")
        assertEquals(IrisChatState.Delivery.Unconfirmed, viewModel.state.value.delivery)
        viewModel.updateDraft("Ipsum")

        receive(IrisFrame(message = service.sent.single().asMessage(1)))

        assertEquals("Ipsum", viewModel.draft)
        assertEquals(IrisChatState.Delivery.Idle, viewModel.state.value.delivery)
    }

    @Test
    fun `an emptied draft is no longer unconfirmed`() = runTest {
        val viewModel = openChat()
        viewModel.ask("Lorem")

        viewModel.updateDraft("")

        assertEquals(IrisChatState.Delivery.Idle, viewModel.state.value.delivery)
        assertEquals(IrisChatState.Delivery.Idle, openChat().state.value.delivery)
    }

    @Test
    fun `a refused question does not hide that the previous one failed`() = runTest {
        service.onSend = { request -> NetworkResponse.Response(request.asMessage(1)) }
        val viewModel = openChat()
        viewModel.ask("Lorem")
        receive(IrisFrame(runId = "run", runState = IrisRunState.Failed))
        service.onSend = { FakeIrisService.refused(HttpStatusCode.TooManyRequests) }

        viewModel.ask("Ipsum")

        assertEquals(IrisRun.Failed, viewModel.run)
        assertEquals("Ipsum", viewModel.draft)
    }

    @Test
    fun `leaving the chat does not cancel a question on its way`() = runTest {
        val response = CompletableDeferred<Unit>()
        var isSent = false
        service.onSend = { request ->
            response.await()
            isSent = true
            NetworkResponse.Response(request.asMessage(1))
        }
        val viewModel = openChat()
        viewModel.ask("Lorem")

        viewModel.viewModelScope.cancel()
        response.complete(Unit)
        runCurrent()

        assertTrue(isSent)
    }

    @Test
    fun `a chat opened from a lecture asks about the lecture`() = runTest {
        val lecture = IrisContext(IrisChatMode.Lecture, 7, "Lorem")
        val viewModel = openChat(context = lecture)
        assertEquals(lecture, viewModel.state.value.displayedContext)

        viewModel.ask("Ipsum?")

        assertEquals(IrisMessageRequest.PendingContext(IrisChatMode.Lecture, 7), service.sent.single().pendingContext)
    }

    @Test
    fun `a chat that is already about the lecture does not switch to it again`() = runTest {
        val lecture = IrisContext(IrisChatMode.Lecture, 7, "Lorem")
        service.onGetSession = {
            NetworkResponse.Response(IrisSession(id = 1, mode = lecture.mode, entityId = lecture.entityId))
        }
        val viewModel = openChat(context = lecture)

        viewModel.ask("Ipsum?")

        assertNull(service.sent.single().pendingContext)
    }

    private fun TestScope.openChat(
        draft: String? = null,
        owner: String = "alice",
        context: IrisContext? = null
    ): IrisChatViewModel {
        val viewModel = IrisChatViewModel(
            courseId = 3,
            sessionId = 1,
            initialContext = context,
            irisService = service,
            savedStateHandle = savedState,
            awaitUserSession = { IrisUserSession(owner) { isSignedIn } },
            now = { Instant.fromEpochMilliseconds(currentTime) },
            coroutineContext = StandardTestDispatcher(testScheduler)
        )
        backgroundScope.launch { viewModel.observe() }
        draft?.let(viewModel::offerDraft)
        runCurrent()
        return viewModel
    }

    context(testScope: TestScope)
    private fun IrisChatViewModel.ask(text: String) {
        updateDraft(text)
        send()
        testScope.runCurrent()
    }

    private suspend fun TestScope.receive(frame: IrisFrame) {
        service.frames.send(WebsocketData.Message(frame))
        runCurrent()
    }

    private val IrisChatViewModel.run get() = state.value.conversation.run

    private val IrisChatViewModel.messageIds get() = state.value.conversation.messages.map { it.id }

    private fun IrisMessageRequest.asMessage(id: Long) = question(id).copy(messageDifferentiator = messageDifferentiator)

    private fun question(id: Long) =
        IrisMessage(id = id, sender = IrisSender.User, content = listOf(IrisContent.Text("Q$id")))

    private fun answer(id: Long, isFinal: Boolean? = null) =
        IrisMessage(id = id, sender = IrisSender.Iris, content = listOf(IrisContent.Text("A$id")), isFinal = isFinal)

    private fun history(vararg messages: IrisMessage) =
        NetworkResponse.Response(IrisSession(id = 1, messages = messages.toList()))
}
