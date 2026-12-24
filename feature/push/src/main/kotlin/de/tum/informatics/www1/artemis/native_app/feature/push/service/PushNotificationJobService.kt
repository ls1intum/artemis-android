package de.tum.informatics.www1.artemis.native_app.feature.push.service

/**
 * Service that can schedule jobs related to the push notification synchronization with the server.
 * These jobs need to be guaranteed to be completed because otherwise weird behaviour can occur (e.g. users receiving push notifications for accounts they have already logged out from.)
 */
interface PushNotificationJobService {

    /**
     * Schedule a job that will upload the firebase id token and the AES key to the server.
     */
    fun scheduleUploadPushNotificationDeviceConfigurationToServer()

    /**
     * Cancels the job that tries to upload the configuration to the server.
     */
    suspend fun cancelPendingUploadPushNotificationDeviceConfigurationToServer()

    /**
     * Schedules a task that signs the user with [authToken] out on the server: it removes the push registration of
     * [firebaseToken], if there is one, and then ends the session. In this order, because the server only accepts the
     * first for a session that has not ended. Each operation is unique work of its own.
     * Returns once the work has been enqueued.
     */
    suspend fun scheduleSignOutOnServer(
        serverUrl: String,
        loginName: String,
        authToken: String,
        firebaseToken: String?,
        operationId: String
    )

    /**
     * Cancels the pending work of notification actions (reply, mark as read, mute).
     */
    suspend fun cancelNotificationActionWork()
}
