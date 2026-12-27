package de.tum.informatics.www1.artemis.native_app.feature.login.custom_instance_selection

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerProfileInfoService
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CustomInstanceSelectionViewModelTest {

    private val profileInfoService = RecordingProfileInfoService()
    private val serverConfigurationService = RecordingServerConfigurationService()

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `reachability check and saved url use the normalized url while the field keeps the input`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModel = CustomInstanceSelectionViewModel(profileInfoService, serverConfigurationService)

        viewModel.updateServerUrl("artemis.example.org")
        advanceUntilIdle()

        assertEquals(listOf("https://artemis.example.org"), profileInfoService.requestedUrls)
        assertEquals(CanReachState.CONNECTED, viewModel.isServerReachable.value)
        assertEquals("artemis.example.org", viewModel.serverUrl.value)

        var done = false
        viewModel.setCustomInstance { done = true }
        advanceUntilIdle()

        assertTrue(done)
        assertEquals(listOf("https://artemis.example.org"), serverConfigurationService.savedUrls)
    }

    @Test
    fun `invalid url fails without a reachability check and is not saved`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModel = CustomInstanceSelectionViewModel(profileInfoService, serverConfigurationService)

        viewModel.updateServerUrl("ftp://artemis.example.org")
        advanceUntilIdle()

        assertEquals(emptyList(), profileInfoService.requestedUrls)
        assertEquals(CanReachState.FAILED, viewModel.isServerReachable.value)

        viewModel.setCustomInstance { }
        advanceUntilIdle()

        assertEquals(emptyList(), serverConfigurationService.savedUrls)
    }

    @Test
    fun `blank url is not checked`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModel = CustomInstanceSelectionViewModel(profileInfoService, serverConfigurationService)

        viewModel.updateServerUrl("   ")
        advanceUntilIdle()

        assertEquals(emptyList(), profileInfoService.requestedUrls)
        assertEquals(CanReachState.UNKNOWN, viewModel.isServerReachable.value)
    }

    @Test
    fun `a server that is not an Artemis server fails`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        profileInfoService.profileInfo = ProfileInfo()
        val viewModel = CustomInstanceSelectionViewModel(profileInfoService, serverConfigurationService)

        viewModel.updateServerUrl("example.org")
        advanceUntilIdle()

        assertEquals(CanReachState.FAILED, viewModel.isServerReachable.value)
    }

    private class RecordingProfileInfoService : ServerProfileInfoService {
        val requestedUrls = mutableListOf<String>()
        var profileInfo = ProfileInfo(activeProfiles = listOf("core", "prod"))

        override suspend fun getServerProfileInfo(serverUrl: String): NetworkResponse<ProfileInfo> {
            requestedUrls += serverUrl
            return NetworkResponse.Response(profileInfo)
        }
    }

    private class RecordingServerConfigurationService : ServerConfigurationService {
        val savedUrls = mutableListOf<String>()

        override val serverUrl: Flow<String> = MutableStateFlow("")

        override suspend fun updateServerUrl(serverUrl: String) {
            savedUrls += serverUrl
        }
    }
}
