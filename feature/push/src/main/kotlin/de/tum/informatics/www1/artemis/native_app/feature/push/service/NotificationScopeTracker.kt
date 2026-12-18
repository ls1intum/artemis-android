package de.tum.informatics.www1.artemis.native_app.feature.push.service

/**
 * Keeps the communication notifications and shortcuts bound to the signed-in account, also when the login expires
 * or the server changes without a logout by the user.
 */
interface NotificationScopeTracker {

    /**
     * Starts following the account and the server for the lifetime of the application.
     */
    fun start()
}
