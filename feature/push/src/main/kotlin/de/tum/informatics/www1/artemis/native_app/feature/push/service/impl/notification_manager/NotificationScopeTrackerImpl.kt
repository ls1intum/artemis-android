package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.NotificationScopeTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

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
        scope.launch {
            // A process that starts logged out may still hold the communications and shortcuts of an old account.
            manager.reconcileScope()
            combine(accountService.authenticationData, serverConfigurationService.serverUrl) { authenticationData, serverUrl ->
                authenticationData to serverUrl
            }.collectLatest {
                // The manager reads the current state itself, so a late call cannot clear a scope that is active now.
                manager.reconcileScope()
            }
        }
    }
}
