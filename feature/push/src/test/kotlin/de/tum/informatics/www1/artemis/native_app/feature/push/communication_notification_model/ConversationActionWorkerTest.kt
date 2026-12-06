package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mark_as_read.MarkConversationAsReadWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute.MuteConversationWorker
import io.ktor.client.plugins.ResponseException
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.UnknownHostException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.seconds

/**
 * The mute and mark as read actions of a notification run as work, the notification is already gone when it runs.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationActionWorkerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val loggedIn = ArtemisContextImpl.LoggedIn(
        serverUrl = "https://artemis.example",
        authToken = "token",
        loginName = "student"
    )

    private val loggedOut = ArtemisContextImpl.ServerSelected(serverUrl = "https://artemis.example")

    @Test
    fun `the action waits until the login has been restored`() = runBlocking {
        for (action in Action.entries) {
            val contextFlow = MutableStateFlow<ArtemisContext>(ArtemisContextImpl.Empty)
            val service = service(NetworkResponse.Response(true))

            val result = async { worker(action, contextFlow, service).doWork() }
            awaitSubscription(contextFlow)
            assertNoRequest(service)
            contextFlow.value = loggedIn

            assertEquals(ListenableWorker.Result.success(), withTimeout(TEST_TIMEOUT) { result.await() })
            assertRequest(action, service)
        }
    }

    @Test
    fun `the action completes when the login follows a logged out state`() = runBlocking {
        for (action in Action.entries) {
            val contextFlow = MutableStateFlow<ArtemisContext>(ArtemisContextImpl.Empty)
            val service = service(NetworkResponse.Response(true))

            val result = async { worker(action, contextFlow, service).doWork() }
            awaitSubscription(contextFlow)
            contextFlow.value = loggedOut
            // The logged out state alone does not end the work.
            delay(200)
            assertFalse(result.isCompleted)
            assertNoRequest(service)
            contextFlow.value = loggedIn

            assertEquals(ListenableWorker.Result.success(), withTimeout(TEST_TIMEOUT) { result.await() })
            assertRequest(action, service)
        }
    }

    @Test
    fun `the action fails without a request when the user stays logged out`() = runBlocking {
        for (action in Action.entries) {
            val service: ConversationService = mockk()

            val result = withTimeout(TEST_TIMEOUT) {
                worker(action, MutableStateFlow(loggedOut), service).doWork()
            }

            assertEquals(ListenableWorker.Result.failure(), result)
            assertNoRequest(service)
        }
    }

    @Test
    fun `the action is retried when the stored login is not loaded in time`() = runBlocking {
        for (action in Action.entries) {
            val service: ConversationService = mockk()

            val result = withTimeout(TEST_TIMEOUT) {
                worker(action, MutableStateFlow(ArtemisContextImpl.Empty), service).doWork()
            }

            assertEquals(ListenableWorker.Result.retry(), result)
            assertNoRequest(service)
        }
    }

    @Test
    fun `the action is retried after a network error`() = runBlocking {
        assertResult(NetworkResponse.Failure(UnknownHostException("artemis.example")), ListenableWorker.Result.retry())
    }

    @Test
    fun `the action is retried after a server error`() = runBlocking {
        assertResult(httpFailure(HttpStatusCode.ServiceUnavailable), ListenableWorker.Result.retry())
        assertResult(httpFailure(HttpStatusCode.TooManyRequests), ListenableWorker.Result.retry())
        assertResult(httpFailure(HttpStatusCode.RequestTimeout), ListenableWorker.Result.retry())
    }

    @Test
    fun `the action fails when the server rejects it`() = runBlocking {
        assertResult(httpFailure(HttpStatusCode.Forbidden), ListenableWorker.Result.failure())
        assertResult(httpFailure(HttpStatusCode.Unauthorized), ListenableWorker.Result.failure())
        assertResult(httpFailure(HttpStatusCode.NotFound), ListenableWorker.Result.failure())
    }

    @Test
    fun `the action succeeds when the server accepts it`() = runBlocking {
        assertResult(NetworkResponse.Response(true), ListenableWorker.Result.success())
    }

    private suspend fun awaitSubscription(contextFlow: MutableStateFlow<ArtemisContext>) {
        // The worker is waiting for the login before it is restored.
        withTimeout(TEST_TIMEOUT) { contextFlow.subscriptionCount.first { it > 0 } }
    }

    private fun assertNoRequest(service: ConversationService) {
        coVerify(exactly = 0) { service.markConversationMuted(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { service.markConversationAsRead(any(), any(), any(), any()) }
    }

    private fun assertRequest(action: Action, service: ConversationService) {
        when (action) {
            Action.MUTE -> coVerify { service.markConversationMuted(3, 11, true, "token", "https://artemis.example") }
            Action.MARK_AS_READ -> coVerify { service.markConversationAsRead(3, 11, "token", "https://artemis.example") }
        }
    }

    private suspend fun assertResult(response: NetworkResponse<Boolean>, expected: ListenableWorker.Result) {
        for (action in Action.entries) {
            val result = withTimeout(TEST_TIMEOUT) {
                worker(action, MutableStateFlow(loggedIn), service(response)).doWork()
            }
            assertEquals(expected, result, "$action with $response")
        }
    }

    private fun httpFailure(status: HttpStatusCode): NetworkResponse<Boolean> {
        val response: HttpResponse = mockk(relaxed = true) {
            every { this@mockk.status } returns status
        }
        return NetworkResponse.Failure(ResponseException(response, ""))
    }

    private fun service(response: NetworkResponse<Boolean>): ConversationService = mockk {
        coEvery { markConversationMuted(any(), any(), any(), any(), any()) } returns response
        coEvery { markConversationAsRead(any(), any(), any(), any()) } returns response
    }

    private fun worker(
        action: Action,
        contextFlow: StateFlow<ArtemisContext>,
        service: ConversationService
    ): CoroutineWorker {
        val contextProvider: ArtemisContextProvider = mockk {
            every { stateFlow } returns contextFlow
        }
        val parameters: WorkerParameters = mockk(relaxed = true) {
            every { inputData } returns workDataOf("course_id" to 3L, "conversation_id" to 11L)
        }
        return when (action) {
            Action.MUTE -> MuteConversationWorker(context, parameters, contextProvider, service)
            Action.MARK_AS_READ -> MarkConversationAsReadWorker(context, parameters, contextProvider, service)
        }
    }

    private companion object {
        // Bounds every wait, the login timeout of the workers is 10 s.
        val TEST_TIMEOUT = 30.seconds
    }

    private enum class Action {
        MUTE,
        MARK_AS_READ
    }
}
