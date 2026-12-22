package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.NotificationScopeTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private const val TAG = "NotificationScopeTracker"

internal class NotificationScopeTrackerImpl(
    private val manager: CommunicationNotificationManager,
    private val accountService: AccountService,
    private val serverConfigurationService: ServerConfigurationService,
    /**
     * Lives as long as the application.
     */
    private val scope: CoroutineScope
) : NotificationScopeTracker {

    override fun start() {
        // The last resort, e.g. for a failing flow: it starts with the application and must not crash it.
        val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Stopped tracking the notification scope", throwable)
        }
        scope.launch(exceptionHandler) {
            // A process that starts logged out may still hold the communications and shortcuts of an old account.
            reconcile()
            val changes = combine(
                accountService.authenticationData,
                serverConfigurationService.serverUrl
            ) { authenticationData, serverUrl ->
                authenticationData to serverUrl
            }
            // One at a time and never cancelled by a newer change, a cancelled cleanup could leave notifications behind.
            // Changes that arrive meanwhile are coalesced, the manager reads the current state itself.
            changes.conflate().collect {
                reconcile()
            }
        }
    }

    /**
     * A failure only skips this reconciliation, the next change of the account or the server is still handled.
     */
    private suspend fun reconcile() {
        try {
            manager.reconcileScope()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not reconcile the notification scope", e)
        }
    }
}
