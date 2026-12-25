package de.tum.informatics.www1.artemis.native_app.core.data

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.ArtemisContextBasedService
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.performAutoReloadingNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ReloadingContentTest {

    private val reload = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val service = object : ArtemisContextBasedService<ArtemisContext.LoggedIn> {
        override val onArtemisContextChanged = MutableStateFlow(loggedIn("alice"))
    }

    private val networkStatus = MutableStateFlow<NetworkStatusProvider.NetworkStatus>(
        NetworkStatusProvider.NetworkStatus.Internet
    )

    private val networkStatusProvider = object : NetworkStatusProvider {
        override val currentNetworkStatus = networkStatus
    }

    private val states = mutableListOf<DataState<String>>()

    private var reports = 0

    private var answer: suspend () -> NetworkResponse<String> = { NetworkResponse.Response("first") }

    @Test
    fun `a failed reload keeps the content and is reported once`() = runTest {
        val content = ReloadingContent<String>()
        collect(content)
        assertEquals(DataState.Success("first"), states.last())
        val loadedStates = states.size

        answer = { failure() }
        reload.tryEmit(Unit)
        assertEquals(true, content.isRefreshing.value)
        advanceTimeBy(10_000)
        networkStatus.value = NetworkStatusProvider.NetworkStatus.Unavailable
        advanceTimeBy(10_000)

        assertEquals(loadedStates, states.size)
        assertEquals(false, content.isRefreshing.value)
        assertEquals(1, reports)

        answer = { NetworkResponse.Response("second") }
        reload.tryEmit(Unit)
        advanceTimeBy(10_000)

        assertEquals(DataState.Success("second"), states.last())
        assertEquals(1, reports)
    }

    @Test
    fun `a failed first load is a failure`() = runTest {
        answer = { failure() }
        collect(ReloadingContent())
        advanceTimeBy(10_000)

        assertIs<DataState.Failure<String>>(states.last())
        assertEquals(0, reports)
    }

    @Test
    fun `the content of another user is not kept`() = runTest {
        collect(ReloadingContent())

        answer = { failure() }
        service.onArtemisContextChanged.value = loggedIn("bob")
        assertIs<DataState.Loading<String>>(states.last())
        advanceTimeBy(10_000)

        assertIs<DataState.Failure<String>>(states.last())
    }

    @Test
    fun `a late answer does not replace a newer one`() = runTest {
        collect(ReloadingContent())
        val lateAnswer = CompletableDeferred<NetworkResponse<String>>()
        answer = { lateAnswer.await() }
        reload.tryEmit(Unit)
        answer = { NetworkResponse.Response("newer") }
        reload.tryEmit(Unit)

        lateAnswer.complete(NetworkResponse.Response("late"))
        advanceTimeBy(10_000)

        assertEquals(DataState.Success("newer"), states.last())
    }

    @Test
    fun `missing parts are kept from the previous content and reported`() = runTest {
        collect(
            ReloadingContent(
                isIncomplete = { it.isEmpty() },
                keepLoadedParts = { previous, new -> new.ifEmpty { previous } }
            )
        )

        answer = { NetworkResponse.Response("") }
        reload.tryEmit(Unit)
        advanceTimeBy(10_000)

        assertEquals(DataState.Success("first"), states.last())
        assertEquals(1, reports)
    }

    private fun TestScope.collect(content: ReloadingContent<String>) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        backgroundScope.launch(dispatcher) {
            content.refreshFailed.collect { reports++ }
        }
        backgroundScope.launch(dispatcher) {
            service.performAutoReloadingNetworkCall(networkStatusProvider, reload, content) { answer() }
                .collect { states += it }
        }
    }

    private fun failure(): NetworkResponse<String> = NetworkResponse.Failure(RuntimeException("Server not available"))

    private fun loggedIn(loginName: String): ArtemisContext.LoggedIn =
        ArtemisContextImpl.LoggedIn("https://artemis.example", "token", loginName)
}
