package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.graphics.Bitmap
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.ui.media.NotificationImageLoader

/**
 * Loads images of the server for the notifications of a session, see [NotificationImageLoader].
 */
internal fun interface NotificationImages {

    /**
     * @param token the session the notification belongs to.
     * @param path a path or address of the image as the server sends it.
     * @return null if the session has ended, it is no file of the server or could not be loaded.
     */
    suspend fun load(token: SessionToken, path: String): Bitmap?

    companion object {
        fun of(sessionGate: SessionGate) = NotificationImages { token, path ->
            // The login of another session is never used for this notification.
            val session = sessionGate.currentSnapshot()?.takeIf { current -> current.token == token }
            val imageUrl = NotificationImageLoader.resolve(path, token.serverUrl)
            if (session == null || imageUrl == null) {
                null
            } else {
                NotificationImageLoader.load(imageUrl, token.serverUrl, session.authToken)
            }
        }
    }
}
