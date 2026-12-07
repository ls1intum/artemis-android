package de.tum.informatics.www1.artemis.native_app.feature.push

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationCipher
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationHandler
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushRegistrationCoordinator
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.android.ext.android.get
import java.security.NoSuchAlgorithmException
import javax.crypto.Cipher
import javax.crypto.NoSuchPaddingException
import kotlin.time.Duration.Companion.seconds

class ArtemisFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        private const val TAG = "ArtemisFirebaseMessagingService"

        private const val Algorithm = "AES/CBC/PKCS7Padding"

        /**
         * The whole handling has to finish within a few seconds, a session that is restored later misses the push.
         */
        private val SESSION_TIMEOUT = 5.seconds

        private val cipher: Cipher? = try {
            Cipher.getInstance(Algorithm)
        } catch (e: NoSuchAlgorithmException) {
            null
        } catch (e: NoSuchPaddingException) {
            null
        }
    }

    private val pushNotificationCipher: PushNotificationCipher = get()
    private val pushNotificationHandler: PushNotificationHandler = get()
    private val sessionGate: SessionGate = get()
    private val pushRegistrationCoordinator: PushRegistrationCoordinator = get()

    /**
     * Whenever this functions is called we need to synchronize the new token with the server.
     */
    override fun onNewToken(token: String) {
        // The coordinator registers the new token if push notifications are enabled for the session.
        pushRegistrationCoordinator.onNewToken()
    }

    // In this method we only have 10 seconds to handle the notification
    override fun onMessageReceived(message: RemoteMessage) {
        Log.d(TAG, "New push notification received")

        // The session is captured first: the notification is only stored and shown while this session is current,
        // the decryption and preparation happen outside of the session gate.
        val session = runBlocking { withTimeoutOrNull(SESSION_TIMEOUT) { sessionGate.awaitSnapshot() } }
        if (session == null) {
            Log.d(TAG, "No session to show the push notification for")
            return
        }

        val payloadCiphertext = message.data["payload"] ?: return
        val iv = message.data["iv"] ?: return

        val payload: String? =
            pushNotificationCipher.decipherPushNotification(payloadCiphertext, iv)
        if (payload == null) {
            Log.d(TAG, "Could not decipher push notification")
            return
        }

        pushNotificationHandler.handleServerPushNotification(session.token, payload)
    }
}
