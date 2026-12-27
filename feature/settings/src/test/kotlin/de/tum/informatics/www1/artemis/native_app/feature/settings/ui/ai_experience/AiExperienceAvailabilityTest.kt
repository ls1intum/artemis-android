package de.tum.informatics.www1.artemis.native_app.feature.settings.ui.ai_experience

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerProfileInfoService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AiExperienceAvailabilityTest {

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val serverUrl = MutableStateFlow("https://with-iris.example")
    private val answers = mapOf(
        "https://with-iris.example" to CompletableDeferred<ProfileInfo>(),
        "https://without-iris.example" to CompletableDeferred()
    )

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `the answer of the previous server is not used for the next one`() {
        val isAvailable = aiExperienceAvailability(
            serverUrl = serverUrl,
            requestReload = emptyFlow(),
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> =
                    flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            },
            serverProfileInfoService = object : ServerProfileInfoService {
                override suspend fun getServerProfileInfo(serverUrl: String): NetworkResponse<ProfileInfo> =
                    NetworkResponse.Response(answers.getValue(serverUrl).await())
            }
        ).stateIn(scope, SharingStarted.Eagerly, false)

        assertFalse(isAvailable.value)
        answers.getValue("https://with-iris.example").complete(ProfileInfo(activeModuleFeatures = listOf("iris")))
        assertTrue(isAvailable.value)

        // The next server has not answered yet.
        serverUrl.value = "https://without-iris.example"
        assertFalse(isAvailable.value)

        answers.getValue("https://without-iris.example").complete(ProfileInfo())
        assertFalse(isAvailable.value)
    }
}
