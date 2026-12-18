package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

/**
 * The activities of the app that notifications and shortcuts open. This module cannot see the app module, so it names
 * them; public, so that a test of the app can check them against the real classes.
 */
object AppActivityClassNames {
    const val MAIN_ACTIVITY = "de.tum.informatics.www1.artemis.native_app.android.ui.MainActivity"

    const val CONVERSATION_BUBBLE_ACTIVITY = "de.tum.informatics.www1.artemis.native_app.android.ui.ConversationBubbleActivity"
}
