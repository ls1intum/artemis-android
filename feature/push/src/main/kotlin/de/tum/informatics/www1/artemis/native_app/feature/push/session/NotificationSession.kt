package de.tum.informatics.www1.artemis.native_app.feature.push.session

import android.content.Intent
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import java.util.Objects

/**
 * Binds the intents of a notification to the session the notification was posted for. The extras name the session,
 * and the generation is part of the identity of the intent, so that a PendingIntent of an ended session is never
 * reused for a newer session. Entry points compare the session with the current one before acting.
 */
object NotificationSession {

    private const val EXTRA_SERVER_URL = "notification_session_server_url"
    private const val EXTRA_LOGIN_NAME = "notification_session_login_name"
    private const val EXTRA_GENERATION = "notification_session_generation"

    fun put(intent: Intent, token: SessionToken): Intent = intent
        .putExtra(EXTRA_SERVER_URL, token.serverUrl)
        .putExtra(EXTRA_LOGIN_NAME, token.loginName)
        .putExtra(EXTRA_GENERATION, token.generation)

    /**
     * @return true if the intent was built for a notification, see [put].
     */
    fun isFromNotification(intent: Intent): Boolean = intent.hasExtra(EXTRA_GENERATION)

    /**
     * @return the session the notification of [intent] was posted for, or null if the intent names none.
     */
    fun read(intent: Intent): SessionToken? {
        val serverUrl = intent.getStringExtra(EXTRA_SERVER_URL) ?: return null
        val loginName = intent.getStringExtra(EXTRA_LOGIN_NAME) ?: return null
        val generation = intent.getLongExtra(EXTRA_GENERATION, -1L)
        if (generation < 0L) return null
        return SessionToken(serverUrl, loginName, generation)
    }

    /**
     * The part of an intent identifier that keeps the intents of different sessions apart.
     */
    fun identity(token: SessionToken): String = "session:${token.generation}"

    /**
     * The request code of a broadcast PendingIntent of the notification with [notificationId].
     */
    fun requestCode(notificationId: Int, token: SessionToken): Int = Objects.hash(notificationId, token.generation)
}
