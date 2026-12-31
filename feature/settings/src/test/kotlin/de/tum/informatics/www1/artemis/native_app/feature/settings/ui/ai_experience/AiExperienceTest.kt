package de.tum.informatics.www1.artemis.native_app.feature.settings.ui.ai_experience

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersion
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AiSelectionUpdateResult
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import de.tum.informatics.www1.artemis.native_app.core.ui.LinkOpener
import de.tum.informatics.www1.artemis.native_app.feature.settings.ui.SettingsScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AiExperienceTest {

    @get:Rule
    val compose = createComposeRule()

    private val service = FakeAccountDataService()

    private fun viewModel() = AiExperienceViewModel(service, Dispatchers.Unconfined)

    @Test
    fun `the cached decision is shown until the server has answered`() {
        service.cached = Account(selectedLLMUsage = AiSelectionDecision.LocalAi)
        val viewModel = viewModel()

        assertEquals(AiSelectionDecision.LocalAi, viewModel.state.value.selection)
        assertEquals(AiExperienceState.Activity.Loading, viewModel.state.value.activity)

        service.answerLoad(AiSelectionDecision.NoAi)

        assertEquals(AiSelectionDecision.NoAi, viewModel.state.value.selection)
        assertEquals(AiExperienceState.Activity.Idle, viewModel.state.value.activity)
    }

    @Test
    fun `a second tap while saving sends nothing`() {
        val viewModel = viewModel()
        service.answerLoad(null)

        viewModel.select(AiSelectionDecision.CloudAi)
        viewModel.select(AiSelectionDecision.NoAi)

        assertEquals(listOf(AiSelectionDecision.CloudAi), service.updates)
        service.update.complete(AiSelectionUpdateResult.Saved(AiSelectionDecision.CloudAi, null))
        assertEquals(AiSelectionDecision.CloudAi, viewModel.state.value.selection)
        assertEquals(AiExperienceState.Activity.Idle, viewModel.state.value.activity)
    }

    @Test
    fun `a decision made while loading is not replaced by the late response`() {
        val viewModel = viewModel()

        viewModel.select(AiSelectionDecision.NoAi)
        service.update.complete(AiSelectionUpdateResult.Saved(AiSelectionDecision.NoAi, null))
        service.answerLoad(AiSelectionDecision.CloudAi)

        assertEquals(AiSelectionDecision.NoAi, viewModel.state.value.selection)
    }

    @Test
    fun `a tap on the cached decision while loading is sent, because the server may have another one`() {
        service.cached = Account(selectedLLMUsage = AiSelectionDecision.NoAi)
        val viewModel = viewModel()

        viewModel.select(AiSelectionDecision.NoAi)
        service.answerLoad(AiSelectionDecision.CloudAi)
        service.update.complete(AiSelectionUpdateResult.Saved(AiSelectionDecision.NoAi, null))

        assertEquals(listOf(AiSelectionDecision.NoAi), service.updates)
        assertEquals(AiSelectionDecision.NoAi, viewModel.state.value.selection)
    }

    @Test
    fun `a refused change keeps the previous decision and says so`() {
        val viewModel = viewModel()
        service.answerLoad(AiSelectionDecision.LocalAi)

        viewModel.select(AiSelectionDecision.CloudAi)
        service.update.complete(AiSelectionUpdateResult.Rejected)

        assertEquals(AiSelectionDecision.LocalAi, viewModel.state.value.selection)
        assertEquals(AiExperienceState.Problem.NotSaved, viewModel.state.value.problem)
    }

    @Test
    fun `no decision is claimed while its state is unknown`() {
        val viewModel = viewModel()
        service.answerLoad(AiSelectionDecision.LocalAi)

        viewModel.select(AiSelectionDecision.CloudAi)
        service.update.complete(AiSelectionUpdateResult.Unconfirmed(serverState = null))

        assertNull(viewModel.state.value.selection)
        assertEquals(AiExperienceState.Problem.Unknown, viewModel.state.value.problem)
    }

    @Test
    fun `a decision that became uncertain while the screen was opened is not claimed`() {
        service.cached = Account(selectedLLMUsage = AiSelectionDecision.NoAi)
        val viewModel = viewModel()
        assertEquals(AiSelectionDecision.NoAi, viewModel.state.value.selection)

        // The change of the screen closed before ends without an answer, and the server stays unreachable.
        service.cached = Account()
        service.load.complete(NetworkResponse.Failure(IOException("offline")))

        assertNull(viewModel.state.value.selection)
        assertEquals(AiExperienceState.Problem.LoadFailed, viewModel.state.value.problem)
    }

    @Test
    fun `a failed load can be repeated`() {
        val viewModel = viewModel()
        service.load.complete(NetworkResponse.Failure(IOException("offline")))
        assertEquals(AiExperienceState.Problem.LoadFailed, viewModel.state.value.problem)

        service.load = CompletableDeferred()
        viewModel.reload()
        service.answerLoad(AiSelectionDecision.CloudAi)

        assertNull(viewModel.state.value.problem)
        assertEquals(AiSelectionDecision.CloudAi, viewModel.state.value.selection)
    }

    @Test
    fun `nothing is preselected before the first decision`() {
        showScreen(AiExperienceState(activity = AiExperienceState.Activity.Idle))

        compose.onAllNodes(isSelected()).fetchSemanticsNodes().let { assertEquals(0, it.size) }
    }

    @Test
    fun `exactly the current decision is selected and another one can be chosen`() {
        val selected = mutableListOf<AiSelectionDecision>()
        showScreen(
            AiExperienceState(selection = AiSelectionDecision.LocalAi, activity = AiExperienceState.Activity.Idle),
            onSelect = selected::add
        )

        compose.onAllNodes(isSelected()).fetchSemanticsNodes().let { assertEquals(1, it.size) }
        compose.onNodeWithText("On-premise AI", substring = true).assertIsSelected()
        compose.onNodeWithText("No AI", substring = true).performScrollTo().performClick()
        assertEquals(listOf(AiSelectionDecision.NoAi), selected)
    }

    @Test
    fun `both options with AI name their models`() {
        showScreen(AiExperienceState(activity = AiExperienceState.Activity.Idle))

        compose.onNodeWithText("Cloud AI", substring = true).assertTextContains("GPT-6", substring = true)
        compose.onNodeWithText("On-premise AI", substring = true).assertTextContains("Qwen 4", substring = true)
    }

    @Test
    fun `the settings offer the choice only if the server has AI features`() {
        val opened = mutableListOf<Unit>()
        showSettings(isAiExperienceAvailable = true) { opened += Unit }

        compose.onNodeWithText("AI Experience").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, opened.size)
    }

    @Test
    fun `the settings hide the choice without AI features`() {
        showSettings(isAiExperienceAvailable = false) {}

        assertEquals(0, compose.onAllNodesWithText("AI Experience").fetchSemanticsNodes().size)
    }

    private fun showScreen(state: AiExperienceState, onSelect: (AiSelectionDecision) -> Unit = {}) {
        compose.setContent {
            MaterialTheme {
                AiExperienceScreen(state = state, onSelect = onSelect, onReload = {}, onLearnMore = {})
            }
        }
    }

    private fun showSettings(isAiExperienceAvailable: Boolean, onOpen: () -> Unit) {
        compose.setContent {
            MaterialTheme {
                SettingsScreen(
                    accountDataState = DataState.Success(Account(username = "alice")),
                    isLoggedIn = true,
                    serverUrl = "",
                    appVersion = AppVersion(1, "1.0.0"),
                    linkOpener = object : LinkOpener {
                        override fun openLink(url: String) = Unit
                    },
                    onRequestLogout = {},
                    onRequestOpenAccountSettings = {},
                    onRequestOpenNotificationSettings = {},
                    isAiExperienceAvailable = isAiExperienceAvailable,
                    onRequestOpenAiExperience = onOpen,
                    onDisplayThirdPartyLicenses = {}
                )
            }
        }
    }

    private class FakeAccountDataService : AccountDataService {
        var cached: Account? = null
        var load = CompletableDeferred<NetworkResponse<Account>>()
        val update = CompletableDeferred<AiSelectionUpdateResult>()
        val updates = mutableListOf<AiSelectionDecision>()

        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()

        fun answerLoad(selection: AiSelectionDecision?) {
            load.complete(NetworkResponse.Response(Account(selectedLLMUsage = selection)))
        }

        override suspend fun getAccountData(): NetworkResponse<Account> = load.await()

        override suspend fun getCachedAccountData(): Account? = cached

        override suspend fun updateAiSelection(selection: AiSelectionDecision): AiSelectionUpdateResult {
            updates += selection
            return update.await()
        }
    }
}
