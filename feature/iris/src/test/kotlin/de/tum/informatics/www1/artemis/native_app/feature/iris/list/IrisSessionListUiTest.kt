package de.tum.informatics.www1.artemis.native_app.feature.iris.list

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSessionSummary
import kotlin.test.assertEquals
import kotlin.time.Clock
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class IrisSessionListUiTest : BaseComposeTest() {

    private val calls = mutableListOf<String>()

    @Test
    fun `without consent the list leads to the AI selection`() {
        show(IrisSessionListState(aiSelection = DataState.Success(null)))

        composeTestRule.onNodeWithText(context.getString(R.string.iris_ai_not_chosen)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.iris_new_chat)).assertDoesNotExist()
        composeTestRule.onNodeWithText(context.getString(R.string.iris_open_ai_experience)).performClick()

        assertEquals(listOf("ai"), calls)
    }

    @Test
    fun `an empty list offers a new chat`() {
        show(state(emptyList()))

        composeTestRule.onNodeWithText(context.getString(R.string.iris_no_chats)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.iris_new_chat)).performClick()

        assertEquals(listOf("create"), calls)
    }

    @Test
    fun `chats that cannot be loaded can be requested again`() {
        show(state(emptyList()).copy(sessions = DataState.Failure(IllegalStateException())))

        composeTestRule.onNodeWithText(context.getString(R.string.iris_try_again)).performClick()

        assertEquals(listOf("refresh"), calls)
    }

    @Test
    fun `a chat is deleted only after a question`() {
        show(state(listOf(IrisSessionSummary(id = 4, title = "Lorem", creationDate = Clock.System.now()))))

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.iris_delete_named_chat, "Lorem")).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.iris_delete_chat_question)).assertIsDisplayed()
        assertEquals(emptyList(), calls)
        composeTestRule.onNodeWithText(context.getString(R.string.iris_delete)).performClick()

        assertEquals(listOf("delete 4"), calls)
    }

    private fun state(sessions: List<IrisSessionSummary>) =
        IrisSessionListState(aiSelection = DataState.Success(AiSelectionDecision.CloudAi), sessions = DataState.Success(sessions))

    private fun show(state: IrisSessionListState) {
        composeTestRule.setContent {
            IrisSessionList(
                state = state,
                selectedSessionId = null,
                collapsingContentState = CollapsingContentState(),
                onRefresh = { calls += "refresh" },
                onOpen = { calls += "open $it" },
                onCreate = { calls += "create" },
                onDelete = { calls += "delete $it" },
                onOpenAiExperience = { calls += "ai" }
            )
        }
    }
}
