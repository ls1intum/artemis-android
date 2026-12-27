package de.tum.informatics.www1.artemis.native_app.feature.faq

import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.FaqRepository
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.FaqRepositoryImpl
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.FaqState
import de.tum.informatics.www1.artemis.native_app.feature.faq.service.remote.FaqRemoteServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.faq.ui.detail.faqDetail
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class FaqLoadingTest : BaseComposeTest() {

    private val requestedPaths = CopyOnWriteArrayList<String>()

    private val networkStatusProvider = object : NetworkStatusProvider {
        override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> =
            flowOf(NetworkStatusProvider.NetworkStatus.Internet)
    }

    private val serverConfigurationService = object : ServerConfigurationService {
        override val serverUrl: Flow<String> = flowOf(SERVER_URL)

        override suspend fun updateServerUrl(serverUrl: String) = Unit
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `incomplete faqs do not hide the list`() {
        val repository = repository(
            contextProvider = contextProvider(courseId = 1),
            response = """[
                {"id": 1, "questionTitle": "Only a question", "faqState": "ACCEPTED"},
                {"id": 2, "questionAnswer": "Only an answer", "faqState": "ARCHIVED"},
                {"id": 3, "categories": [
                    "no json",
                    "{\"color\":\"#ff0000\"}",
                    "{\"category\":\"No colour\"}",
                    "{\"color\":\"reddish\",\"category\":\"Unknown colour\"}",
                    "{\"color\":\"#ff0000\",\"category\":\"Red\",\"order\":1}"
                ]}
            ]"""
        )

        val faqs = runBlocking { withTimeout(5_000) { repository.getFaqs().filterSuccess().first() } }

        assertEquals(listOf("Only a question", "", ""), faqs.map { it.questionTitle })
        assertEquals(listOf("", "Only an answer", ""), faqs.map { it.questionAnswer })
        assertEquals(FaqState.ACCEPTED, faqs[0].faqState)
        assertNull(faqs[1].faqState)
        assertEquals(listOf("No colour", "Unknown colour", "Red"), faqs[2].categories.map { it.name })
        assertEquals(
            listOf(Color.GRAY, Color.GRAY, Color.RED),
            faqs[2].categories.map { it.color.toArgb() }
        )
    }

    @Test
    fun `a link opens the faq when no course is selected yet`() {
        openLink(contextProvider(courseId = null))

        assertEquals(listOf(FAQ_PATH), requestedPaths.distinct())
    }

    @Test
    fun `a link never asks the previously selected course`() {
        openLink(contextProvider(courseId = 1))

        assertEquals(listOf(FAQ_PATH), requestedPaths.distinct())
    }

    @OptIn(ExperimentalTestApi::class)
    private fun openLink(contextProvider: ArtemisContextProvider) {
        val repository = repository(
            contextProvider = contextProvider,
            response = """{"id": 3, "questionTitle": "How to submit", "questionAnswer": "Click the button"}"""
        )
        startKoin {
            modules(
                faqModule,
                module {
                    single<FaqRepository> { repository }
                    single<ServerConfigurationService> { serverConfigurationService }
                }
            )
        }

        lateinit var navController: NavHostController
        composeTestRule.setContent {
            navController = rememberNavController()
            CompositionLocalProvider(LocalArtemisContextProvider provides contextProvider) {
                NavHost(navController, startDestination = "start") {
                    composable("start") {}
                    faqDetail()
                }
            }
        }
        composeTestRule.runOnIdle {
            navController.navigate(Uri.parse("artemis://courses/2/faq?faqId=3"))
        }

        composeTestRule.waitUntilExactlyOneExists(hasText("How to submit"), 5_000)
    }

    private fun contextProvider(courseId: Long?) = object : ArtemisContextProvider {
        override val stateFlow = MutableStateFlow<ArtemisContext>(
            ArtemisContextImpl.LoggedIn(SERVER_URL, "token", "student")
        )

        init {
            if (courseId != null) setCourseId(courseId)
        }

        override fun setCourseId(courseId: Long) {
            stateFlow.value = ArtemisContextImpl.Course(SERVER_URL, "token", "student", courseId)
        }

        override fun clearCourseId() = Unit
    }

    private fun repository(contextProvider: ArtemisContextProvider, response: String): FaqRepository {
        val engine = MockEngine { request ->
            requestedPaths += request.url.encodedPath
            respond(
                content = response,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val client = HttpClient(engine) {
            install(ContentNegotiation) { json(JsonProvider().applicationJsonConfiguration) }
        }
        val remoteService = FaqRemoteServiceImpl(
            ktorProvider = object : KtorProvider {
                override val ktorClient = client
            },
            artemisContextProvider = contextProvider
        )
        return FaqRepositoryImpl(remoteService, networkStatusProvider)
    }

    private companion object {
        const val SERVER_URL = "https://artemis.example"
        const val FAQ_PATH = "/api/communication/courses/2/faqs/3"
    }
}
