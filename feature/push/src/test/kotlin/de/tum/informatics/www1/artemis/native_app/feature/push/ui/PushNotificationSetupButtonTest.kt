package de.tum.informatics.www1.artemis.native_app.feature.push.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PushNotificationSetupButtonTest {

    @get:Rule
    val compose = createComposeRule()

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `the button that finishes the setup has a name for screen readers`() {
        var isDone = false
        show(isInitialNotificationSettingsScreen = true, onDone = { isDone = true })

        compose.onNodeWithContentDescription("Continue").performClick()
        compose.waitForIdle()

        assertTrue(isDone)
    }

    @Test
    fun `the setup shows the illustration`() {
        show(isInitialNotificationSettingsScreen = true)

        compose.onNodeWithTag(TEST_TAG_PUSH_SETUP_ILLUSTRATION).assertExists()
    }

    @Test
    fun `the settings do not show the illustration`() {
        show(isInitialNotificationSettingsScreen = false)

        compose.onNodeWithTag(TEST_TAG_PUSH_SETUP_ILLUSTRATION).assertDoesNotExist()
    }

    @Test
    fun `the text on privacy is not cut`() {
        show(isInitialNotificationSettingsScreen = false)

        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Push notifications are entirely optional.", substring = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(Int.MAX_VALUE, layouts.single().layoutInput.maxLines)
    }

    private fun show(isInitialNotificationSettingsScreen: Boolean, onDone: () -> Unit = {}) {
        val serverConfigurationService = mockk<ServerConfigurationService>()
        every { serverConfigurationService.serverUrl } returns flowOf("https://artemis.example")
        val accountService = mockk<AccountService>()
        every { accountService.authenticationData } returns flowOf(
            AccountService.AuthenticationData.LoggedIn(authToken = "token", username = "ada")
        )
        val configurationService = mockk<PushNotificationConfigurationService>()
        every { configurationService.getArePushNotificationsEnabledFlow(any()) } returns flowOf(false)
        val settingsViewModel = PushNotificationSettingsViewModel(
            serverConfigurationService = serverConfigurationService,
            accountService = accountService,
            pushNotificationConfigurationService = configurationService
        )
        startKoin {
            modules(module { viewModel { settingsViewModel } })
        }
        compose.setContent {
            MaterialTheme {
                PushNotificationSettingsScreen(
                    isInitialNotificationSettingsScreen = isInitialNotificationSettingsScreen,
                    onDone = onDone
                )
            }
        }
    }
}
