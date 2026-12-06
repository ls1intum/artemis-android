package de.tum.informatics.www1.artemis.native_app.feature.push.session

import com.google.firebase.installations.FirebaseInstallations
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await

/**
 * The firebase operations the [PushRegistrationCoordinator] needs. Every suspending operation returns only once the
 * underlying firebase task has completed.
 */
interface FirebaseTokenOperations {

    /**
     * Whether firebase generates tokens automatically. Persisted by firebase among app restarts.
     */
    var isAutoInitEnabled: Boolean

    /**
     * @return the current token, a new one is generated if none exists.
     */
    suspend fun getToken(): String

    suspend fun deleteToken()

    suspend fun deleteInstallation()
}

internal class FirebaseMessagingTokenOperations : FirebaseTokenOperations {

    override var isAutoInitEnabled: Boolean
        get() = FirebaseMessaging.getInstance().isAutoInitEnabled
        set(value) {
            FirebaseMessaging.getInstance().isAutoInitEnabled = value
        }

    override suspend fun getToken(): String = FirebaseMessaging.getInstance().token.await()

    override suspend fun deleteToken() {
        FirebaseMessaging.getInstance().deleteToken().await()
    }

    override suspend fun deleteInstallation() {
        FirebaseInstallations.getInstance().delete().await()
    }
}
