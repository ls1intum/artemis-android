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
     * Schedules a task that tells the server that the user with [authToken] no longer wants to receive push
     * notifications on [firebaseToken]. Each operation is unique work of its own.
     * Returns once the work has been enqueued.
     */
    suspend fun scheduleUnsubscribeFromNotifications(
        serverUrl: String,
        loginName: String,
        authToken: String,
        firebaseToken: String,
        operationId: String
    )

    /**
     * Cancels the pending work of notification actions (reply, mark as read, mute).
     */
    suspend fun cancelNotificationActionWork()
}
