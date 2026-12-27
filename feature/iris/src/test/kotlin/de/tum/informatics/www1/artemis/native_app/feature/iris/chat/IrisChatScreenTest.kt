package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSender
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class IrisChatScreenTest : BaseComposeTest() {

    private val calls = mutableListOf<String>()

    private val question = IrisMessage(id = 1, sender = IrisSender.User, content = listOf(IrisContent.Text("Lorem")))

    @Test
    fun `while Iris answers nothing can be sent`() {
        show(IrisChatState(conversation(IrisRun.Waiting(1))), draft = "Ipsum")

        composeTestRule.onNodeWithText(context.getString(R.string.iris_thinking)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(context.getString(R.string.iris_send)).assertIsNotEnabled()
    }

    @Test
    fun `a failed run can be tried again`() {
        show(IrisChatState(conversation(IrisRun.Failed)))

        composeTestRule.onNodeWithText(context.getString(R.string.iris_run_failed)).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.iris_try_again)).performClick()

        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun `a run without sign of life can be refreshed or asked in a new chat`() {
        show(IrisChatState(conversation(IrisRun.StatusUnknown)))

        composeTestRule.onNodeWithText(context.getString(R.string.iris_refresh)).performClick()
        composeTestRule.onNodeWithText(context.getString(R.string.iris_ask_in_new_chat)).performClick()

        assertEquals(listOf("reload", "ask in new chat"), calls)
    }

    @Test
    fun `an unconfirmed question is only sent again on purpose`() {
        show(IrisChatState(conversation(IrisRun.None), delivery = IrisChatState.Delivery.Unconfirmed), draft = "Ipsum")

        composeTestRule.onNodeWithContentDescription(context.getString(R.string.iris_send)).assertDoesNotExist()
        composeTestRule.onNodeWithText(context.getString(R.string.iris_send_again)).performClick()

        assertEquals(listOf("send"), calls)
    }

    private fun conversation(run: IrisRun) =
        IrisConversation(courseId = 3, messages = listOf(question), isLoaded = true, run = run)

    private fun show(state: IrisChatState, draft: String = "") {
        composeTestRule.setContent {
            IrisChatScreen(
                state = state,
                draft = draft,
                navigationIcon = {},
                actions = IrisChatActions(
                    onSend = { calls += "send" },
                    onReload = { calls += "reload" },
                    onRetry = { calls += "retry" },
                    onAskInNewChat = { calls += "ask in new chat" }
                )
            )
        }
    }
}
