package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.FaqRepository
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AutoCompletionUseCaseTest {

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
