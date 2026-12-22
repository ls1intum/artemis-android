package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Taps on general notifications reach the activity of the app, which other apps can start too, with any extras. The
 * intents of a general notification therefore carry a token that only the app can compute, so that another app cannot
 * make the app remove one of its notifications.
 */
internal object GeneralNotificationTapToken {

    private const val PREFERENCES = "push_general_notification_tap"
    private const val KEY_SECRET = "secret"
    private const val ALGORITHM = "SHA-256"
    private const val SECRET_BYTES = 32

    /**
     * The hash of the secret, which has a fixed length, and the notification. Other apps see neither the secret nor any
     * token, the extras of the intents of a notification are only readable by the app.
     */
    fun of(context: Context, courseId: Long, notificationId: Int): String {
        val digest = MessageDigest.getInstance(ALGORITHM).run {
            update(secret(context))
            digest("general:$courseId:$notificationId".toByteArray())
        }
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }

    fun isValid(context: Context, courseId: Long, notificationId: Int, token: String?): Boolean {
        if (token == null) return false
        return MessageDigest.isEqual(of(context, courseId, notificationId).toByteArray(), token.toByteArray())
    }

    /**
     * Created once per installation and kept in the private storage of the app.
     */
    @Synchronized
    private fun secret(context: Context): ByteArray {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        preferences.getString(KEY_SECRET, null)?.let { stored -> return Base64.decode(stored, Base64.NO_WRAP) }
        val secret = ByteArray(SECRET_BYTES).also(SecureRandom()::nextBytes)
        preferences.edit(commit = true) { putString(KEY_SECRET, Base64.encodeToString(secret, Base64.NO_WRAP)) }
        return secret
    }
}
