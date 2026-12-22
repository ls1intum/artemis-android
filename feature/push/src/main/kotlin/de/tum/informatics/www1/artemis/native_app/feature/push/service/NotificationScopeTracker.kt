package de.tum.informatics.www1.artemis.native_app.feature.push.service

/**
 * Keeps the communication notifications and shortcuts bound to the signed-in account, also when another account or
 * server is signed in without a logout by the user.
 */
interface NotificationScopeTracker {

    /**
     * Starts following the account and the server for the lifetime of the application.
     */
    fun start()
}
