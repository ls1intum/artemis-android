package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.graphics.Bitmap
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.ui.media.NotificationImageLoader
import kotlinx.coroutines.flow.first

/**
 * Loads images of the server that is signed in for notifications, see [NotificationImageLoader].
 */
internal fun interface NotificationImages {

    /**
     * @param path a path or address of the image as the server sends it.
     * @return null if it is no file of the server or could not be loaded.
     */
    suspend fun load(path: String): Bitmap?

    companion object {
        fun of(serverConfigurationService: ServerConfigurationService, accountService: AccountService) = NotificationImages { path ->
            val serverUrl = serverConfigurationService.serverUrl.first()
            val authentication = accountService.authenticationData.first() as? AccountService.AuthenticationData.LoggedIn
            val imageUrl = NotificationImageLoader.resolve(path, serverUrl)
            if (authentication == null || imageUrl == null) {
                null
            } else {
                NotificationImageLoader.load(imageUrl, serverUrl, authentication.authToken)
            }
        }
    }
}
