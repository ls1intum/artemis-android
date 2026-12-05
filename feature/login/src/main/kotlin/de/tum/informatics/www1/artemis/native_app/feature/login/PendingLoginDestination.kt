package de.tum.informatics.www1.artemis.native_app.feature.login

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A deep link that arrived while the login flow is shown, e.g. from tapping a notification.
 * The login flow takes it over as its next destination without being restarted.
 */
object PendingLoginDestination {
    val destination = MutableStateFlow<String?>(null)
}
