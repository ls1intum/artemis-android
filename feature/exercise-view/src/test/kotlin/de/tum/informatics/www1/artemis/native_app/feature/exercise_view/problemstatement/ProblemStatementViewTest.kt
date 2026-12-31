package de.tum.informatics.www1.artemis.native_app.feature.exercise_view.problemstatement

import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.ProgrammingSubmission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.ui.LinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement.ProblemStatement
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement.ProblemStatementView
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement.ProblemStatementViewModel
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.ProblemStatementService
import java.time.Duration
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ProblemStatementViewTest {
    private val service = FakeProblemStatementService()

    @get:Rule
    val koin = KoinTestRule.create {
        modules(
            module {
                viewModel { ProblemStatementViewModel(service, OnlineStatusProvider) }
            }
        )
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val openedLinks = mutableListOf<String>()
    private var exercise: Exercise by mutableStateOf(TextExercise(id = 1, problemStatement = "Short text"))

    @Test
    fun `the statement is loaded into a web view that follows the height of its content`() {
        show()

        val webView = assertNotNull(findWebView())
        val page = shadowOf(webView).lastLoadDataWithBaseURL
        assertTrue(page.data.startsWith("<p>Short text</p>"))
        assertEquals(SERVER_URL, page.baseUrl)
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, webView.layoutParams.height)
        assertEquals("jwt=token", CookieManager.getInstance().getCookie(SERVER_URL))
        assertNull(CookieManager.getInstance().getCookie("https://images.example"))
    }

    @Test
    @Config(qualifiers = "night")
    fun `a light app shows a light statement although the system is dark`() {
        show(isAppDark = false)

        assertFalse(service.requests.last().darkMode)
    }

    @Test
    fun `a dark app shows a dark statement`() {
        show(isAppDark = true)

        assertTrue(service.requests.last().darkMode)
    }

    @Test
    @Config(qualifiers = "de")
    fun `a German app shows a German statement`() {
        show()

        assertEquals("de", service.requests.last().language)
    }

    @Test
    @Config(qualifiers = "fr")
    fun `the statement is English if the app does not support the language`() {
        show()

        assertEquals("en", service.requests.last().language)
    }

    @Test
    fun `a failure can be retried`() {
        service.isFailing = true
        show()
        // The request is repeated a few times before it counts as failed.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        compose.onNodeWithText("The problem statement could not be loaded.").assertIsDisplayed()
        assertNull(findWebView())

        service.isFailing = false
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()

        assertNotNull(findWebView())
    }

    @Test
    fun `an exercise without a statement says so`() {
        exercise = TextExercise(id = 1, problemStatement = " ")
        show()

        compose.onNodeWithText("No problem statement available.").assertIsDisplayed()
        assertTrue(service.requests.isEmpty())
    }

    @Test
    fun `the tasks show the latest test result`() {
        exercise = programmingExercise(
            Result(id = 8, successful = false),
            Result(id = 9, successful = true),
            Result(id = 10, assessmentType = Exercise.AssessmentType.AUTOMATIC_ATHENA)
        )
        show()

        assertEquals(
            ProblemStatement.Result(participationId = 7, resultId = 9, isSuccessful = true),
            service.requests.last().result
        )
    }

    @Test
    fun `the statement stays while a new test result is loaded`() {
        exercise = programmingExercise(Result(id = 8))
        show()
        val webView = findWebView()

        service.isWaiting = true
        exercise = programmingExercise(Result(id = 8), Result(id = 9))
        compose.waitForIdle()

        assertEquals(listOf(8L, 9L), service.requests.map { it.result?.resultId })
        assertNotNull(webView)
        assertEquals(webView, findWebView())
    }

    @Test
    fun `links open in the app and not in the statement`() {
        show()
        val webView = assertNotNull(findWebView())
        val client = shadowOf(webView).webViewClient

        assertTrue(client.shouldOverrideUrlLoading(webView, Request("https://docs.example", isClicked = true)))
        assertTrue(client.shouldOverrideUrlLoading(webView, Request("https://redirect.example", isClicked = false)))

        assertEquals(listOf("https://docs.example"), openedLinks)
    }

    private fun programmingExercise(vararg results: Result) = ProgrammingExercise(
        id = 1,
        problemStatement = "[task][Sort](<testid>1</testid>)",
        studentParticipations = listOf(
            StudentParticipation.StudentParticipationImpl(
                id = 7,
                testRun = false,
                submissions = listOf(ProgrammingSubmission(results = results.toList()))
            )
        )
    )

    private fun show(isAppDark: Boolean = false) {
        val linkOpener = object : LinkOpener {
            override fun openLink(url: String) {
                openedLinks += url
            }
        }
        compose.setContent {
            MaterialTheme(if (isAppDark) darkColorScheme() else lightColorScheme()) {
                CompositionLocalProvider(
                    LocalArtemisContextProvider provides LoggedInContextProvider,
                    LocalLinkOpener provides linkOpener
                ) {
                    ProblemStatementView(modifier = Modifier, exercise = exercise)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun findWebView(view: View = compose.activity.window.decorView): WebView? = when (view) {
        is WebView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findWebView(view.getChildAt(it)) }
        else -> null
    }

    private class FakeProblemStatementService : ProblemStatementService {
        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = flowOf(LoggedInContextProvider.session)
        val requests = mutableListOf<ProblemStatement>()
        var isFailing = false
        var isWaiting = false

        override suspend fun render(problemStatement: ProblemStatement): NetworkResponse<String> {
            requests += problemStatement
            if (isWaiting) awaitCancellation()
            return if (isFailing) {
                NetworkResponse.Failure(IllegalStateException())
            } else {
                NetworkResponse.Response("<p>${problemStatement.markdown}</p>")
            }
        }
    }

    private object LoggedInContextProvider : ArtemisContextProvider {
        val session = ArtemisContextImpl.LoggedIn(SERVER_URL, "token", "student")
        override val stateFlow = MutableStateFlow<ArtemisContext>(session)
        override fun setCourseId(courseId: Long) = Unit
        override fun clearCourseId() = Unit
    }

    private object OnlineStatusProvider : NetworkStatusProvider {
        override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> =
            flowOf(NetworkStatusProvider.NetworkStatus.Internet)
    }

    private class Request(private val url: String, private val isClicked: Boolean) : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(url)
        override fun isForMainFrame() = true
        override fun isRedirect() = false
        override fun hasGesture() = isClicked
        override fun getMethod() = "GET"
        override fun getRequestHeaders(): Map<String, String> = emptyMap()
    }

    private companion object {
        const val SERVER_URL = "https://artemis.example"
    }
}
