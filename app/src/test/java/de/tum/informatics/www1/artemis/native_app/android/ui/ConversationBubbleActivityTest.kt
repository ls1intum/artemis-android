package de.tum.informatics.www1.artemis.native_app.android.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.view.View
import androidx.activity.addCallback
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.ui.LinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.link_resolving.MarkdownLinkResolver
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.link_resolving.MarkdownLinkResolverImpl
import de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageKind
import de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.ArtemisImageProviderStub
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.FaqRepository
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.conversationModule
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.network.MetisModificationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.ReplyTextStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.saved_posts.service.SavedPostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.MetisService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.DisplayPriority
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.UserRole
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.sharedConversationModule
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.TEST_TAG_PROFILE_PICTURE_INITIALS
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.TEST_TAG_USER_PROFILE_DIALOG
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationAccountScope
import io.mockk.coEvery
import io.noties.markwon.LinkResolver
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import kotlin.time.Clock
import de.tum.informatics.www1.artemis.native_app.core.ui.R as CoreUiR
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R as ConversationR

/**
 * The bubble shows one conversation of the account its notification was posted for, with the services faked behind
 * the real view model of the conversation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class)
@Category(UnitTest::class)
class ConversationBubbleActivityTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private val courseId = 3L
    private val conversationId = 11L
    private val postId = 5L
    private val postContent = "Hello from the bubble"
    private val serverUrl = "https://artemis.example/"
    private val username = "alice"

    private val application: Application = ApplicationProvider.getApplicationContext()

    private val authenticationData =
        MutableStateFlow<AccountService.AuthenticationData>(AccountService.AuthenticationData.LoggedIn("token", username))
    private val selectedServerUrl = MutableStateFlow(serverUrl)

    private val accountService = object : AccountService {
        override val authenticationData = this@ConversationBubbleActivityTest.authenticationData

        override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = Unit

        override suspend fun logout() {
            authenticationData.value = AccountService.AuthenticationData.NotLoggedIn
        }
    }

    private val serverConfigurationService = object : ServerConfigurationService {
        override val serverUrl = selectedServerUrl

        override suspend fun updateServerUrl(serverUrl: String) {
            selectedServerUrl.value = serverUrl
        }
    }

    private val markdownLinkResolver = OpenerCapturingMarkdownLinkResolver()

    /** The bubble activities that reached STARTED, which a bubble the guard rejected must never reach. */
    private val startedBubbles = mutableListOf<Activity>()

    private val lifecycleRecorder = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            if (activity is ConversationBubbleActivity) startedBubbles += activity
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    @Before
    fun setUp() {
        ArtemisImageProviderStub.setup(application)
        application.registerActivityLifecycleCallbacks(lifecycleRecorder)
        loadKoinModules(
            listOf(
                conversationModule,
                sharedConversationModule,
                module {
                    single<Context> { application }
                    single<Application> { application }
                    single<AccountService> { accountService }
                    single<ServerConfigurationService> { serverConfigurationService }
                    single<NetworkStatusProvider> {
                        mockk { every { currentNetworkStatus } returns flowOf(NetworkStatusProvider.NetworkStatus.Internet) }
                    }
                    single<WebsocketProvider> {
                        mockk(relaxed = true) {
                            every { connectionState } returns emptyFlow()
                            every { isConnected } returns flowOf(true)
                        }
                    }
                    single<ConversationService> {
                        mockk(relaxed = true) {
                            coEvery { getConversations(courseId, any(), any()) } returns
                                NetworkResponse.Response(listOf(conversation()))
                        }
                    }
                    single<MetisService> {
                        mockk(relaxed = true) {
                            coEvery { getPosts(any(), any(), any(), any(), any()) } returns NetworkResponse.Response(emptyList())
                        }
                    }
                    single<MetisStorageService> {
                        mockk(relaxed = true) {
                            every { getLatestKnownPost(any(), any(), any()) } returns flowOf(null)
                            every { getStoredPosts(any(), any()) } answers { StoredPostsPagingSource(listOf(storedPost())) }
                            every { getStandalonePost(storedPost().clientPostId) } returns flowOf(storedPost())
                        }
                    }
                    single<MetisModificationService> { mockk(relaxed = true) }
                    single<SavedPostService> { mockk(relaxed = true) }
                    single<ReplyTextStorageService> { mockk(relaxed = true) }
                    single<CreatePostService> { mockk(relaxed = true) }
                    single<FaqRepository> { mockk(relaxed = true) }
                    single<CourseService> {
                        mockk(relaxed = true) { every { onArtemisContextChanged } returns emptyFlow() }
                    }
                    single<AccountDataService> {
                        mockk(relaxed = true) {
                            // The id of the signed in user is loaded once the login is known.
                            every { onArtemisContextChanged } returns
                                flowOf(ArtemisContextImpl.LoggedIn(serverUrl, "token", username))
                            coEvery { getAccountData() } returns NetworkResponse.Response(Account(id = 20))
                        }
                    }
                    single<ArtemisImageProvider> { ArtemisImageProviderStub() }
                    single<MarkdownLinkResolver> { markdownLinkResolver }
                    single<ArtemisContextProvider> {
                        mockk(relaxed = true) {
                            every { stateFlow } returns MutableStateFlow<ArtemisContext>(ArtemisContextImpl.Empty)
                        }
                    }
                }
            )
        )
    }

    @After
    fun stopTestServices() {
        application.unregisterActivityLifecycleCallbacks(lifecycleRecorder)
        org.koin.core.context.stopKoin()
    }

    @Test
    fun `finishes when logged out`() {
        authenticationData.value = AccountService.AuthenticationData.NotLoggedIn

        launch(bubbleIntent()).use { scenario ->
            assertEquals(Lifecycle.State.DESTROYED, scenario.state)
        }
        assertNeverStarted()
    }

    @Test
    fun `finishes when the account scope differs from the current account`() {
        val otherUser = bubbleIntent(accountScope = notificationAccountScope("bob", serverUrl))
        val otherServer = bubbleIntent(accountScope = notificationAccountScope(username, "https://other.example/"))

        for (intent in listOf(otherUser, otherServer)) {
            launch(intent).use { scenario ->
                assertEquals(Lifecycle.State.DESTROYED, scenario.state)
            }
        }
        assertNeverStarted()
    }

    @Test
    fun `finishes when the ids are missing or not positive`() {
        val intents = listOf(
            bubbleIntent().apply { removeExtra(ConversationBubbleActivity.EXTRA_COURSE_ID) },
            bubbleIntent().apply { removeExtra(ConversationBubbleActivity.EXTRA_CONVERSATION_ID) },
            bubbleIntent().apply { removeExtra(ConversationBubbleActivity.EXTRA_ACCOUNT_SCOPE) },
            bubbleIntent().putExtra(ConversationBubbleActivity.EXTRA_COURSE_ID, 0L),
            bubbleIntent().putExtra(ConversationBubbleActivity.EXTRA_CONVERSATION_ID, -1L),
        )

        for (intent in intents) {
            launch(intent).use { scenario ->
                assertEquals("Extras: ${intent.extras}", Lifecycle.State.DESTROYED, scenario.state)
            }
        }
        assertNeverStarted()
    }

    @Test
    fun `shows the conversation`() {
        launch(bubbleIntent()).use { scenario ->
            awaitText(postContent)

            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            composeTestRule.onNodeWithText(postContent).assertExists()
        }
    }

    @Test
    fun `opens and closes a thread inside the bubble`() {
        val threadTitle = application.getString(ConversationR.string.thread_view_title)

        launch(bubbleIntent()).use { scenario ->
            awaitText(postContent)

            composeTestRule.onNodeWithText(postContent).performClick()
            awaitText(threadTitle)

            scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
            awaitText(postContent)
            composeTestRule.onNodeWithText(threadTitle).assertDoesNotExist()
            scenario.onActivity { activity -> assertFalse(activity.isFinishing) }

            // Robolectric finishes the activity here, where a device only collapses the bubble.
            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
                assertTrue(activity.isFinishing)
            }
        }
    }

    @Test
    fun `an artemis link opens MainActivity, an external https link opens a Custom Tab`() {
        val artemisLink = "artemis://courses/$courseId/exercises/7"
        val externalLink = "https://www.example.com/page"

        launch(bubbleIntent()).use { scenario ->
            awaitText(postContent)

            clickMarkdownLink(scenario, artemisLink)
            val mainActivityIntent = shadowOf(application).nextStartedActivity
            assertEquals(MainActivity::class.java.name, mainActivityIntent.component?.className)
            assertEquals(Intent.ACTION_VIEW, mainActivityIntent.action)
            assertEquals(artemisLink, mainActivityIntent.dataString)
            assertTrue(mainActivityIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)

            clickMarkdownLink(scenario, externalLink)
            val customTabIntent = shadowOf(application).nextStartedActivity
            assertEquals(Intent.ACTION_VIEW, customTabIntent.action)
            assertEquals(externalLink, customTabIntent.dataString)
            assertTrue(customTabIntent.hasExtra(CustomTabsIntent.EXTRA_SESSION))
            assertEquals(null, customTabIntent.component)
            assertTrue(customTabIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        }
    }

    @Test
    fun `a link without an app to open it does not crash the bubble`() {
        launch(bubbleIntent()).use { scenario ->
            awaitText(postContent)
            // No browser is installed, so starting the Custom Tab fails like on a device without one.
            shadowOf(application).checkActivities(true)

            clickMarkdownLink(scenario, "https://www.example.com/page")

            assertEquals(null, shadowOf(application).nextStartedActivity)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test
    fun `media and lecture provider pages open full screen`() {
        val pdfLink = "https://artemis.example/api/files/slides.pdf"
        val providerPage = MediaPageRequest(
            "https://video.example/watch/1",
            "Lecture",
            "lecture/1/unit/2",
            "scope",
            MediaPageKind.VIDEO,
            null
        )

        launch(bubbleIntent()).use { scenario ->
            awaitText(postContent)

            clickMarkdownLink(scenario, pdfLink)
            val mediaIntent = shadowOf(application).nextStartedActivity
            assertEquals(LectureMediaActivity::class.java.name, mediaIntent.component?.className)
            assertTrue(mediaIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)

            scenario.onActivity { assertTrue(providedLinkOpener().openLectureProviderPage(providerPage)) }
            val providerIntent = shadowOf(application).nextStartedActivity
            assertEquals(LectureWebVideoActivity::class.java.name, providerIntent.component?.className)
            assertTrue(providerIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        }
    }

    @Test
    fun `the back button of the top bar acts like the system back`() {
        launch(bubbleIntent()).use { scenario ->
            awaitText(postContent)
            var isBackDispatched = false
            // Observes the dispatcher instead of letting Robolectric finish the activity, a device collapses the
            // bubble on back where finish would dismiss it.
            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.addCallback(activity) { isBackDispatched = true }
            }

            composeTestRule.onNodeWithContentDescription("Back").performClick()

            assertTrue(isBackDispatched)
            scenario.onActivity { activity -> assertFalse(activity.isFinishing) }
        }
    }

    @Test
    fun `an open thread survives a recreation`() {
        val threadTitle = application.getString(ConversationR.string.thread_view_title)

        launch(bubbleIntent()).use { scenario ->
            awaitText(postContent)
            composeTestRule.onNodeWithText(postContent).performClick()
            awaitText(threadTitle)

            scenario.recreate()
            shadowOf(Looper.getMainLooper()).idle()

            awaitText(threadTitle)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            scenario.onActivity { activity -> assertFalse(activity.isFinishing) }
        }
    }

    @Test
    fun `finishes when the account changes while open`() {
        val changes = listOf<Pair<String, () -> Unit>>(
            "another user" to {
                authenticationData.value = AccountService.AuthenticationData.LoggedIn("other-token", "bob")
            },
            "logout" to { authenticationData.value = AccountService.AuthenticationData.NotLoggedIn },
            "server switch" to { selectedServerUrl.value = "https://other.example/" }
        )

        for ((name, change) in changes) {
            authenticationData.value = AccountService.AuthenticationData.LoggedIn("token", username)
            selectedServerUrl.value = serverUrl

            launch(bubbleIntent()).use { scenario ->
                awaitText(postContent)

                change()
                shadowOf(Looper.getMainLooper()).idle()

                scenario.onActivity { activity -> assertTrue(name, activity.isFinishing) }
            }
        }
    }

    @Test
    fun `lecture media links are checked before they open MainActivity`() {
        val malformedLink = "artemis://courses/1/lecture-media"
        val validLink = "artemis://courses/2/lecture-media?referenceType=slide&reference=%2342"

        launch(bubbleIntent()).use { scenario ->
            awaitText(postContent)

            clickMarkdownLink(scenario, malformedLink)
            assertEquals(null, shadowOf(application).nextStartedActivity)
            assertEquals(
                application.getString(CoreUiR.string.lecture_media_invalid),
                ShadowToast.getTextOfLatestToast()
            )

            clickMarkdownLink(scenario, validLink)
            val mainActivityIntent = shadowOf(application).nextStartedActivity
            assertEquals(MainActivity::class.java.name, mainActivityIntent.component?.className)
            assertEquals(validLink, mainActivityIntent.dataString)
        }
    }

    @Test
    fun `tapping the profile picture of a sender opens the profile dialog`() {
        launch(bubbleIntent()).use { _ ->
            awaitText(postContent)

            // The top bar shows the same initials for the chat partner, the picture of the post is in the chat list.
            composeTestRule
                .onNode(hasTestTag(TEST_TAG_PROFILE_PICTURE_INITIALS) and hasAnyAncestor(hasScrollAction()))
                .performClick()

            composeTestRule.waitUntil(timeoutMillis = 10_000) {
                composeTestRule.onAllNodesWithTag(TEST_TAG_USER_PROFILE_DIALOG).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    private fun assertNeverStarted() {
        assertEquals("The bubble got past its guard", emptyList<Activity>(), startedBubbles)
    }

    /** Resolves the link the way Markwon does when a link in a rendered post is tapped. */
    private fun clickMarkdownLink(scenario: ActivityScenario<ConversationBubbleActivity>, link: String) {
        scenario.onActivity { activity ->
            val linkResolver = checkNotNull(markdownLinkResolver.linkResolver) { "No post was rendered" }
            linkResolver.resolve(View(activity), link)
        }
    }

    private fun providedLinkOpener(): LinkOpener =
        checkNotNull(markdownLinkResolver.linkOpener) { "No post was rendered" }

    private fun launch(intent: Intent): ActivityScenario<ConversationBubbleActivity> =
        ActivityScenario.launch<ConversationBubbleActivity>(intent).also {
            shadowOf(Looper.getMainLooper()).idle()
        }

    private fun bubbleIntent(
        accountScope: String = notificationAccountScope(username, serverUrl)
    ): Intent =
        Intent(application, ConversationBubbleActivity::class.java)
            .putExtra(ConversationBubbleActivity.EXTRA_COURSE_ID, courseId)
            .putExtra(ConversationBubbleActivity.EXTRA_CONVERSATION_ID, conversationId)
            .putExtra(ConversationBubbleActivity.EXTRA_ACCOUNT_SCOPE, accountScope)

    private fun awaitText(text: String) {
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun conversation(): OneToOneChat =
        OneToOneChat(
            id = conversationId,
            members = listOf(
                ConversationUser(id = 20, name = "Alice", imageUrl = null, isRequestingUser = true),
                ConversationUser(id = 1234, name = "Other user", imageUrl = null, isRequestingUser = false)
            )
        )

    private fun storedPost(): PostPojo =
        PostPojo(
            clientPostId = "client-id-$postId",
            serverPostId = postId,
            content = postContent,
            resolved = false,
            updatedDate = null,
            creationDate = Clock.System.now(),
            authorId = 1234,
            title = null,
            authorName = "Other user",
            authorRole = UserRole.USER,
            authorImageUrl = null,
            courseWideContext = null,
            tags = emptyList(),
            answers = emptyList(),
            reactions = emptyList(),
            displayPriority = DisplayPriority.NONE,
            isSaved = false,
            hasForwardedMessages = false
        )

    /**
     * The real resolver, which also keeps what the composition of the bubble provides, so that the tests open links
     * through the opener of the activity instead of one of their own.
     */
    private class OpenerCapturingMarkdownLinkResolver : MarkdownLinkResolver {
        var linkOpener: LinkOpener? = null
        var linkResolver: LinkResolver? = null

        @Composable
        override fun rememberMarkdownLinkResolver(): LinkResolver {
            val currentLinkOpener = LocalLinkOpener.current
            val resolver = MarkdownLinkResolverImpl().rememberMarkdownLinkResolver()
            SideEffect {
                linkOpener = currentLinkOpener
                linkResolver = resolver
            }
            return resolver
        }
    }

    private class StoredPostsPagingSource(private val posts: List<PostPojo>) : PagingSource<Int, PostPojo>() {
        override fun getRefreshKey(state: PagingState<Int, PostPojo>): Int? = null

        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, PostPojo> =
            LoadResult.Page(data = posts, prevKey = null, nextKey = null)
    }
}
