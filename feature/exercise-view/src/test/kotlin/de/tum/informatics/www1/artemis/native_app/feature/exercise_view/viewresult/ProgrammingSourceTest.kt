package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.R
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalTestApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ProgrammingSourceTest : BaseComposeTest() {

    private val session = ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "student")

    private val content = ReviewContent(
        submission = ReviewSubmission(id = 11, commitHash = "a".repeat(40)),
        feedback = listOf(ReviewFeedback(id = 1, reference = "file:src/Search.java_line:0"))
    )

    @Volatile
    private var isListAvailable = false

    @Volatile
    private var isFileAvailable = true

    private var selected by mutableStateOf<Int?>(null)

    private var isDenied = false

    private val filesUnavailable get() = context.getString(R.string.review_files_unavailable)
    private val sourceUnavailable get() = context.getString(R.string.review_source_unavailable)
    private val retry get() = context.getString(R.string.review_retry)

    @Test
    fun `without the list of files the file of the chosen feedback can be read`() {
        setupUi()
        waitForText(filesUnavailable)
        composeTestRule.onNodeWithText(sourceUnavailable).assertDoesNotExist()

        selected = 0

        waitForText("class Search {}")
        composeTestRule.onNodeWithText("src/Search.java").assertExists()
        composeTestRule.onNodeWithText(filesUnavailable).assertExists()
        assertFalse(isDenied)
    }

    @Test
    fun `the list of files can be loaded again`() {
        setupUi()
        waitForText(filesUnavailable)

        isListAvailable = true
        composeTestRule.onNodeWithText(retry).performClick()

        waitForText("class Search {}")
        composeTestRule.onNodeWithText(filesUnavailable).assertDoesNotExist()
        composeTestRule.onNodeWithText(retry).assertDoesNotExist()
    }

    @Test
    fun `a file that cannot be loaded is still reported`() {
        isFileAvailable = false
        selected = 0
        setupUi()

        waitForText(sourceUnavailable)
        composeTestRule.onNodeWithText(retry).assertExists()
    }

    private fun waitForText(text: String) {
        composeTestRule.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)
    }

    private fun setupUi() {
        val engine = MockEngine { request ->
            if (request.url.encodedPath.endsWith("/files")) {
                if (isListAvailable) respond("""{"src/Search.java":"FILE"}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                else respond("", HttpStatusCode.InternalServerError)
            } else {
                if (isFileAvailable) respond("class Search {}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.OctetStream.toString()))
                else respond("", HttpStatusCode.NotFound)
            }
        }
        val client = HttpClient(engine) { install(ContentNegotiation) { json(JsonProvider().applicationJsonConfiguration) } }
        val service = ResultReviewService(object : KtorProvider { override val ktorClient = client })

        composeTestRule.setContent {
            Column {
                ProgrammingSource(
                    content = content,
                    target = ReviewTarget(5, 11, Result(id = 7), null),
                    service = service,
                    session = session,
                    selected = selected,
                    onDenied = { isDenied = true }
                )
            }
        }
    }
}
