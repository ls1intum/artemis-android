package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat

/**
 * Publishes and removes the shortcuts of the app, a thin adapter over [ShortcutManagerCompat].
 */
internal interface ShortcutPublisher {

    /**
     * @return false if the system did not publish the shortcut.
     */
    fun push(shortcut: ShortcutInfoCompat): Boolean

    /**
     * @return the shortcut with the id as the system keeps it, null if there is none.
     */
    fun find(id: String): ShortcutInfoCompat?

    /**
     * Removes the shortcuts everywhere the system keeps them, a pinned shortcut can only be disabled.
     */
    fun remove(ids: List<String>)

    fun removeAll()

    companion object {
        fun system(context: Context): ShortcutPublisher = SystemShortcutPublisher(context)
    }
}

/**
 * The shortcuts that the app publishes, the system keeps a removed dynamic shortcut while it is cached or pinned.
 */
private const val ALL_SHORTCUTS =
    ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or ShortcutManagerCompat.FLAG_MATCH_CACHED or ShortcutManagerCompat.FLAG_MATCH_PINNED

private class SystemShortcutPublisher(private val context: Context) : ShortcutPublisher {

    override fun push(shortcut: ShortcutInfoCompat): Boolean =
        ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)

    override fun find(id: String): ShortcutInfoCompat? = ShortcutManagerCompat.getShortcuts(context, ALL_SHORTCUTS)
        .firstOrNull { shortcut -> shortcut.id == id }

    override fun remove(ids: List<String>) {
        ShortcutManagerCompat.removeDynamicShortcuts(context, ids)
        // A long-lived shortcut stays cached while the system still uses it, e.g. for a shown notification.
        ShortcutManagerCompat.removeLongLivedShortcuts(context, ids)
        ShortcutManagerCompat.disableShortcuts(context, ids, null)
    }

    override fun removeAll() {
        // Read before removing, the dynamic shortcuts are not listed anymore afterwards.
        val known = ShortcutManagerCompat.getShortcuts(context, ALL_SHORTCUTS)
        ShortcutManagerCompat.removeAllDynamicShortcuts(context)
        ShortcutManagerCompat.removeLongLivedShortcuts(context, known.map { it.id })
        val pinned = known.filter { it.isPinned }.map { it.id }
        if (pinned.isNotEmpty()) {
            ShortcutManagerCompat.disableShortcuts(context, pinned, null)
        }
    }
}
