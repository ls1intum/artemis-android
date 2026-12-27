package de.tum.informatics.www1.artemis.native_app.feature.push.service

import android.content.Context
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification

interface NotificationManager {

    /**
     * Shows the notification only while the session of [token], for which it was received, is current.
     */
    suspend fun popNotification(
        context: Context,
        token: SessionToken,
        artemisNotification: ArtemisNotification<*>
    )
}
