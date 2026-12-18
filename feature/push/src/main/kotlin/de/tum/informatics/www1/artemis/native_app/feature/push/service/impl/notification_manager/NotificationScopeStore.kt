package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import android.content.Context
import androidx.core.content.edit

/**
 * Remembers which account the stored communications and shortcuts belong to, and which login session was closed by a
 * logout. Persisted, so that a process that starts later, e.g. for a push, still knows both.
 */
internal class NotificationScopeStore(context: Context) {

    private val preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    /**
     * The account scope of the stored communications and shortcuts, null if nothing belongs to an account.
     */
    var activeScope: String?
        get() = preferences.getString(KEY_ACTIVE_SCOPE, null)
        // Written synchronously, a push may start a new process right after a logout.
        set(value) = preferences.edit(commit = true) { putString(KEY_ACTIVE_SCOPE, value) }

    /**
     * The hash of the login session that was logged out but may still be signed in for a moment, null if none.
     */
    var closedSession: String?
        get() = preferences.getString(KEY_CLOSED_SESSION, null)
        set(value) = preferences.edit(commit = true) { putString(KEY_CLOSED_SESSION, value) }

    /**
     * The scopes of the accounts whose shortcuts are still to be removed, e.g. because the system rejected it.
     */
    var obsoleteScopes: Set<String>
        // A copy, the returned set must not be modified.
        get() = preferences.getStringSet(KEY_OBSOLETE_SCOPES, null).orEmpty().toSet()
        set(value) = preferences.edit(commit = true) { putStringSet(KEY_OBSOLETE_SCOPES, value) }

    private companion object {
        const val FILE_NAME = "push_notification_scope"
        const val KEY_ACTIVE_SCOPE = "active_scope"
        const val KEY_CLOSED_SESSION = "closed_session"
        const val KEY_OBSOLETE_SCOPES = "obsolete_scopes"
    }
}
