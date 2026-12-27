package de.tum.informatics.www1.artemis.native_app.feature.push.service

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken

interface PushNotificationHandler {

    /**
     * Handles the receiving of a push notification. The push notification has to be decrypted.
     * Based on the type stores it and shows it to the user, only while the session of [token], for which it was
     * received, is current.
     */
    fun handleServerPushNotification(token: SessionToken, payload: String)
}
