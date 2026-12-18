package de.tum.informatics.www1.artemis.native_app.android.ui

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.tum.informatics.www1.artemis.native_app.android.ui.theme.AppTheme
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalWindowSizeClassProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.WindowSizeClassProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.link_resolving.LocalMarkdownLinkResolver
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.ConversationScreen
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.LocalVisibleMetisContextManager
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContextManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ConversationBubbleExtras
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationAccountScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.android.get
import org.koin.compose.koinInject

/**
 * Shows one conversation inside the bubble of its notification. The bubble belongs to the account the notification
 * was posted for, so the activity only shows the conversation while that account is signed in.
 */
class ConversationBubbleActivity : AppCompatActivity() {

    private val accountService: AccountService = get()
    private val serverConfigurationService: ServerConfigurationService = get()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val courseId = intent.getLongExtra(EXTRA_COURSE_ID, 0L)
        val conversationId = intent.getLongExtra(EXTRA_CONVERSATION_ID, 0L)
        val accountScope = intent.getStringExtra(EXTRA_ACCOUNT_SCOPE)
        if (courseId <= 0L || conversationId <= 0L || accountScope == null) {
            finish()
            return
        }

        // The conversation can only be loaded with the login of its account, the ids alone are ambiguous across
        // accounts and servers.
        val isOpenedForCurrentAccount = runBlocking { currentAccountScope().first() == accountScope }
        if (!isOpenedForCurrentAccount) {
            finish()
            return
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                currentAccountScope().first { scope -> scope != accountScope }
                finish()
            }
        }

        val linkOpener = BubbleLinkOpener(this)

        setContent {
            AppTheme {
                CompositionLocalProvider(
                    LocalVisibleMetisContextManager provides remember { BubbleVisibleMetisContextManager() },
                    LocalWindowSizeClassProvider provides CompactWindowSizeClassProvider,
                    LocalLinkOpener provides linkOpener,
                    LocalArtemisImageProvider provides koinInject(),
                    LocalMarkdownLinkResolver provides koinInject(),
                    LocalArtemisContextProvider provides koinInject()
                ) {
                    var threadPostId: StandalonePostId? by rememberSaveable { mutableStateOf(null) }

                    // The bubble has no navigation, so back leaves the thread before it closes the bubble.
                    BackHandler(enabled = threadPostId != null) {
                        threadPostId = null
                    }

                    ConversationScreen(
                        modifier = Modifier.fillMaxSize(),
                        courseId = courseId,
                        conversationId = conversationId,
                        threadPostId = threadPostId,
                        onOpenThread = { postId -> threadPostId = postId },
                        onCloseThread = { threadPostId = null },
                        // Like the system back, which collapses the bubble on a device, finish would dismiss it.
                        onCloseConversation = { onBackPressedDispatcher.onBackPressed() },
                        // The details of the conversation are not available in the bubble, so the app opens the
                        // conversation instead.
                        onNavigateToSettings = {
                            linkOpener.openLink(
                                CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId, conversationId)
                            )
                        },
                        onSidebarToggle = {}
                    )
                }
            }
        }
    }

    /** The scope of the signed in account, null while signed out. */
    private fun currentAccountScope(): Flow<String?> =
        combine(accountService.authenticationData, serverConfigurationService.serverUrl) { authenticationData, serverUrl ->
            when (authenticationData) {
                is AccountService.AuthenticationData.LoggedIn -> notificationAccountScope(
                    username = authenticationData.username,
                    serverUrl = serverUrl
                )

                AccountService.AuthenticationData.NotLoggedIn -> null
            }
        }

    companion object {
        // The notification of the conversation, in feature/push, puts them.
        const val EXTRA_COURSE_ID = ConversationBubbleExtras.COURSE_ID
        const val EXTRA_CONVERSATION_ID = ConversationBubbleExtras.CONVERSATION_ID
        const val EXTRA_ACCOUNT_SCOPE = ConversationBubbleExtras.ACCOUNT_SCOPE
    }
}

/**
 * Keeps track of the visible conversation, e.g. for the profile dialog of its members, but unlike the manager of
 * [MainActivity] does not delete the notifications of the visible conversation: that would also remove this bubble.
 */
private class BubbleVisibleMetisContextManager : VisibleMetisContextManager {

    private val metisContexts = mutableListOf<VisibleMetisContext>()

    override fun registerMetisContext(metisContext: VisibleMetisContext) {
        metisContexts += metisContext
    }

    override fun unregisterMetisContext(metisContext: VisibleMetisContext) {
        metisContexts -= metisContext
    }

    override fun getRegisteredMetisContexts(): List<VisibleMetisContext> = metisContexts.toList()
}

/** A bubble is always a small window, independent of the size of the screen. */
private object CompactWindowSizeClassProvider : WindowSizeClassProvider {
    @Composable
    override fun provideWindowSizeClass(): WindowSizeClass =
        remember { WindowSizeClass.calculateFromSize(DpSize(360.dp, 640.dp)) }
}
