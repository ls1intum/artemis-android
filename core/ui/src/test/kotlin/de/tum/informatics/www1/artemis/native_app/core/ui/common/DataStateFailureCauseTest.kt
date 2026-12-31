package de.tum.informatics.www1.artemis.native_app.core.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.ContentNotFoundException
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.performNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.data.service.StudentReviewHttpException
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import java.io.IOException
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertIs

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class DataStateFailureCauseTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `content that does not exist is named without offering to try again`() {
        show(serverAnswer(404))

        assertCause("This content does not exist or is no longer available.", canRetry = false)
    }

    @Test
    fun `missing access is named without offering to try again`() {
        show(serverAnswer(403))

        assertCause("You do not have access to this content.", canRetry = false)
    }

    @Test
    fun `an error of the server is named`() {
        show(serverAnswer(500))

        assertCause("An error occurred on the server. Please try again later.", canRetry = true)
    }

    @Test
    fun `a missing connection is named`() {
        show(IOException())

        assertCause("There is no connection to the server. Check your internet connection.", canRetry = true)
    }

    @Test
    fun `the status of a review request is used as well`() {
        show(StudentReviewHttpException(404))

        assertCause("This content does not exist or is no longer available.", canRetry = false)
    }

    @Test
    fun `content missing in the answer of the server is named without offering to try again`() {
        show(ContentNotFoundException("Conversation not found"))

        assertCause("This content does not exist or is no longer available.", canRetry = false)
    }

    @Test
    fun `an unknown cause is not guessed`() {
        show(IllegalStateException())

        composeTestRule.onNodeWithText("server", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("content", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("Try again").assertExists()
    }

    private fun assertCause(text: String, canRetry: Boolean) {
        composeTestRule.onNodeWithText("Could not load the exercise.").assertExists()
        composeTestRule.onNodeWithText(text).assertExists()
        composeTestRule.onNodeWithText("Try again").run { if (canRetry) assertExists() else assertDoesNotExist() }
    }

    private fun show(cause: Throwable) {
        composeTestRule.setContent {
            BasicDataStateUi<Unit>(
                modifier = Modifier,
                dataState = DataState.Failure(cause),
                failureText = "Could not load the exercise.",
                retryButtonText = "Try again",
                onClickRetry = {}
            ) { }
        }
    }

    private fun serverAnswer(code: Int): Throwable = runBlocking {
        val server = MockWebServer().apply { start() }
        server.enqueue(MockResponse(code = code))
        val client = HttpClient { expectSuccess = true }
        val response = performNetworkCall { client.get(server.url("/").toString()) }
        server.close()
        assertIs<NetworkResponse.Failure<*>>(response).exception
    }
}
