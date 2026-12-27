package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.FaqRepository
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.Faq
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete.AutoCompleteHint
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete.AutoCompletionUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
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

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AutoCompletionFaqFailureTest {

    @Test
    fun `channels are suggested when the faqs cannot be loaded`() =
        assertChannelIsSuggested(DataState.Failure(RuntimeException("FAQs not available")))

    @Test
    fun `channels are suggested while the faqs are still loading`() =
        assertChannelIsSuggested(DataState.Loading())

    private fun assertChannelIsSuggested(faqs: DataState<List<Faq>>) = runTest {
        val conversationService = mockk<ConversationService> {
            coEvery { getConversations(any(), any(), any()) } returns
                    NetworkResponse.Response(listOf(ChannelChat(id = 2, name = "random")))
        }
        val accountService = mockk<AccountService> {
            every { authenticationData } returns flowOf(AccountService.AuthenticationData.LoggedIn("token", "student"))
        }
        val serverConfigurationService = mockk<ServerConfigurationService> {
            every { serverUrl } returns flowOf("https://artemis.example")
        }
        val useCase = AutoCompletionUseCase(
            courseId = 1,
            metisContext = MetisContext.Course(1),
            viewModelScope = backgroundScope,
            conversationService = conversationService,
            faqRepository = object : FaqRepository {
                override fun getFaqs(): Flow<DataState<List<Faq>>> = flowOf(faqs)

                override fun getFaq(courseId: Long, faqId: Long): Flow<DataState<Faq>> = error("Not used")
            },
            accountService = accountService,
            serverConfigurationService = serverConfigurationService,
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus = flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            },
            course = MutableStateFlow(DataState.Success(Course(id = 1, faqEnabled = true))),
            coroutineContext = UnconfinedTestDispatcher(testScheduler)
        )

        val hints = useCase.produceAutoCompleteHints('#', "ran").filterSuccess().first()

        assertEquals(listOf("Channel:2"), hints.flatMap { it.items }.filterIsInstance<AutoCompleteHint.Data>().map { it.id })
    }
}
