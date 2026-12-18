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
     * Whether a removal of all shortcuts is still to be done, e.g. because the system rejected it.
     */
    var pendingShortcutCleanup: Boolean
        get() = preferences.getBoolean(KEY_PENDING_SHORTCUT_CLEANUP, false)
        set(value) = preferences.edit(commit = true) { putBoolean(KEY_PENDING_SHORTCUT_CLEANUP, value) }

    private companion object {
        const val FILE_NAME = "push_notification_scope"
        const val KEY_ACTIVE_SCOPE = "active_scope"
        const val KEY_CLOSED_SESSION = "closed_session"
        const val KEY_PENDING_SHORTCUT_CLEANUP = "pending_shortcut_cleanup"
    }
}
