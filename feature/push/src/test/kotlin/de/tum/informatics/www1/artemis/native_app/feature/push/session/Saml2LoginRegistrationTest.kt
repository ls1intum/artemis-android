package de.tum.informatics.www1.artemis.native_app.feature.push.session

import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.feature.login.saml2_login.Saml2LoginViewModel
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.LoginService
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushRegistrationTestRig.Companion.SERVER
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Rule
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The SAML2 login registers for push notifications like the other login paths.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class Saml2LoginRegistrationTest {

    /**
     * A broken lock or lifetime shows up as a waiting test, it fails instead of hanging.
     */
    @get:Rule
    val timeout: Timeout = Timeout.seconds(30)

    private val rig = PushRegistrationTestRig(ApplicationProvider.getApplicationContext())

    private val accountService: AccountService = mockk {
        coEvery { storeAccessToken(any(), any()) } returns true
    }

    private val viewModel by lazy {
        Saml2LoginViewModel(
            rememberMe = true,
            serverConfigurationService = mockk<ServerConfigurationService> {
                every { serverUrl } returns flowOf(SERVER)
            },
            networkStatusProvider = mockk<NetworkStatusProvider> {
                every { currentNetworkStatus } returns emptyFlow()
            },
            loginService = mockk<LoginService>(),
            accountService = accountService,
            pushNotificationConfigurationService = rig.configuration,
            pushRegistrationCoordinator = rig.coordinator
        )
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        rig.close()
    }

    @Test
    fun `the SAML2 login registers before the session is admitted if push is enabled`() = runBlocking {
        rig.configuration.enabled.value = mapOf(SERVER to true)
        var isDone = false

        viewModel.saveAccessToken(rig.jwt("alice")) { isDone = true }
        eventually { isDone }

        assertEquals("alice", rig.gate.currentSnapshot()?.token?.loginName)
        assertEquals(mapOf("token-1" to "alice"), rig.server.registrations.mapValues { it.value.substringBefore("@") })
        coVerify(exactly = 0) { accountService.storeAccessToken(any(), any()) }
    }

    @Test
    fun `the SAML2 login fails if the required registration fails`() = runBlocking {
        rig.configuration.enabled.value = mapOf(SERVER to true)
        rig.server.failUpload = true
        var isDone = false

        viewModel.saveAccessToken(rig.jwt("alice")) { isDone = true }
        eventually { rig.jobs.unsubscribes.isNotEmpty() }

        assertEquals(false, isDone)
        assertEquals(null, rig.gate.currentSnapshot())
    }

    @Test
    fun `the SAML2 login without push starts the session without registering`() = runBlocking {
        var isDone = false

        viewModel.saveAccessToken(rig.jwt("alice")) { isDone = true }
        eventually { isDone }

        coVerify(exactly = 1) { accountService.storeAccessToken(any(), true) }
        assertTrue(rig.server.uploads.isEmpty())
    }
}
