package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.FileUploadExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ModelingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.UnknownExercise
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.PostArtemisMarkdownTransformer
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.FaqRepository
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.Faq
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.FaqState
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.ArtemisShareLink
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The markup that the composer's # picker inserts for course 1.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AutoCompletionUseCaseTest {

    private val course = Course(
        id = 1,
        faqEnabled = true,
        exercises = listOf(
            FileUploadExercise(id = 11, title = "Upload"),
            ModelingExercise(id = 12, title = "Model"),
            ProgrammingExercise(id = 13, title = "Code"),
            QuizExercise(id = 14, title = "Quiz"),
            TextExercise(id = 15, title = "Essay"),
            UnknownExercise(id = 16, title = "Unknown")
        ),
        lectures = listOf(Lecture(id = 7, title = "Intro"))
    )

    private val faq = Faq(3, "How?", "Like this.", emptyList(), FaqState.ACCEPTED)

    private fun TestScope.useCase(): AutoCompletionUseCase {
        val useCase = AutoCompletionUseCase(
            courseId = 1,
            metisContext = MetisContext.Conversation(1, 2),
            viewModelScope = backgroundScope,
            conversationService = mockk<ConversationService> {
                coEvery { getConversations(any(), any(), any()) } returns NetworkResponse.Response(
                    listOf(ChannelChat(id = 9, name = "general"), OneToOneChat(id = 2, members = emptyList()))
                )
            },
            faqRepository = mockk<FaqRepository> {
                every { getFaqs() } returns flowOf(DataState.Success(listOf(faq)))
            },
            accountService = mockk<AccountService> {
                every { authenticationData } returns flowOf(AccountService.AuthenticationData.LoggedIn("token", "user"))
            },
            serverConfigurationService = mockk<ServerConfigurationService> {
                every { serverUrl } returns flowOf("https://artemis.example/")
            },
            networkStatusProvider = NetworkStatusProviderStub(),
            course = MutableStateFlow(DataState.Success(course))
        )
        // Lets the use case learn that the course has FAQs enabled.
        runCurrent()
        return useCase
    }

    private suspend fun AutoCompletionUseCase.pickerTexts(): List<String> {
        val hints = produceAutoCompleteHints('#', "").first { it is DataState.Success && it.data.size == 4 }
        return (hints as DataState.Success).data.flatMap { collection ->
            collection.items.map { (it as AutoCompleteHint.Data).replacementText }
        }
    }

    @Test
    fun `the picker inserts the same markup as before`() = runTest {
        assertEquals(
            listOf(
                "[file-upload]Upload(/courses/1/exercises/11)[/file-upload]",
                "[modeling]Model(/courses/1/exercises/12)[/modeling]",
                "[programming]Code(/courses/1/exercises/13)[/programming]",
                "[quiz]Quiz(/courses/1/exercises/14)[/quiz]",
                "[text]Essay(/courses/1/exercises/15)[/text]",
                "[lecture]Intro(/courses/1/lectures/7)[/lecture]",
                "[channel]general(9)[/channel]",
                "[faq]How?(/courses/1/faq?faqId=3)[/faq]"
            ),
            useCase().pickerTexts()
        )
    }

    @Test
    fun `a shared reference renders like a picked one`() = runTest {
        val useCase = useCase()
        val picked = useCase.pickerTexts()
        val shared = listOf(
            ArtemisShareLink.Target.Exercise(courseId = 1, exerciseId = 11),
            ArtemisShareLink.Target.Exercise(courseId = 1, exerciseId = 12),
            ArtemisShareLink.Target.Exercise(courseId = 1, exerciseId = 13),
            ArtemisShareLink.Target.Exercise(courseId = 1, exerciseId = 14),
            ArtemisShareLink.Target.Exercise(courseId = 1, exerciseId = 15),
            ArtemisShareLink.Target.Lecture(courseId = 1, lectureId = 7),
            ArtemisShareLink.Target.Channel(courseId = 1, conversationId = 9),
            ArtemisShareLink.Target.Faq(courseId = 1, faqId = 3)
        ).map { useCase.resolveReference(it) }
        assertEquals(picked, shared)

        val transformer = PostArtemisMarkdownTransformer("https://artemis.example", 1)
        val rendered = shared.map { transformer.transformMarkdown(it.orEmpty()) }
        assertEquals(picked.map { transformer.transformMarkdown(it) }, rendered)
        // An in-app link with the type icon, not the URL that was shared.
        assertTrue(rendered[2].contains("  [Code](artemis://courses/1/exercises/13)"), rendered[2])
        assertTrue(rendered[2].contains("![](android.resource:"), rendered[2])
    }

    @Test
    fun `lectures are suggested regardless of upper and lower case`() = runTest(UnconfinedTestDispatcher()) {
        val course = Course(
            id = 1,
            lectures = listOf(Lecture(id = 3, title = "Sorting"), Lecture(id = 4, title = "Graphs"))
        )
        val useCase = AutoCompletionUseCase(
            courseId = 1,
            metisContext = MetisContext.Course(1),
            viewModelScope = backgroundScope,
            conversationService = mockk<ConversationService> {
                coEvery { getConversations(any(), any(), any()) } returns NetworkResponse.Response(emptyList())
            },
            faqRepository = mockk<FaqRepository> {
                every { getFaqs() } returns flowOf(DataState.Success(emptyList()))
            },
            accountService = mockk<AccountService> {
                every { authenticationData } returns
                    flowOf(AccountService.AuthenticationData.LoggedIn(authToken = "token", username = "student"))
            },
            serverConfigurationService = mockk<ServerConfigurationService> {
                every { serverUrl } returns flowOf("https://artemis.example")
            },
            networkStatusProvider = mockk<NetworkStatusProvider> {
                every { currentNetworkStatus } returns flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            },
            course = MutableStateFlow(DataState.Success(course))
        )

        val hints = useCase.produceAutoCompleteHints('#', "sort").filterSuccess().first()

        assertEquals(listOf("Lecture:3"), hints.flatMap { it.items }.map { (it as AutoCompleteHint.Data).id })
    }
}
