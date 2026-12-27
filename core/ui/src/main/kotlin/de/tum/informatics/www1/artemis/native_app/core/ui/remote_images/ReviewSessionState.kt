package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.collectArtemisContextAsState

/** State of the account/server snapshot that one student-review screen is pinned to. */
sealed interface ReviewSessionState {
    /** The app's login state has not been restored from storage yet. */
    data object Loading : ReviewSessionState

    /** The review is pinned to this session; it is used for every protected read. */
    data class Active(val session: ArtemisContext.LoggedIn) : ReviewSessionState

    /** There is no login, or the account or server changed after the review was opened. */
    data object Unavailable : ReviewSessionState
}

/** The token may differ: the server renews it from time to time, and the old one stays valid until it expires. */
fun sameReviewSession(session: ArtemisContext.LoggedIn, current: ArtemisContext): Boolean =
    current is ArtemisContext.LoggedIn && session.serverUrl == current.serverUrl &&
        session.loginName == current.loginName

/**
 * Resolves the review session from the pinned (first logged-in) session and the current context. The context provider
 * starts out [ArtemisContext] "empty" until stored settings have loaded, which is a loading state and not an error.
 */
fun resolveReviewSession(pinned: ArtemisContext.LoggedIn?, current: ArtemisContext): ReviewSessionState = when {
    pinned != null -> if (sameReviewSession(pinned, current)) ReviewSessionState.Active(pinned) else ReviewSessionState.Unavailable
    current is ArtemisContext.LoggedIn -> ReviewSessionState.Active(current)
    current is ArtemisContextImpl.Empty -> ReviewSessionState.Loading
    else -> ReviewSessionState.Unavailable
}

private class PinnedReviewSession {
    var session: ArtemisContext.LoggedIn? = null
}

/**
 * Observes the login state and pins the first logged-in session. A different account/server must reopen from its own
 * exercise, so the pinned session is neither saved nor refreshed.
 */
@Composable
fun rememberReviewSessionState(contextProvider: ArtemisContextProvider): ReviewSessionState {
    val context by contextProvider.collectArtemisContextAsState()
    val pinned = remember { PinnedReviewSession() }
    val state = resolveReviewSession(pinned.session, context)
    if (pinned.session == null && state is ReviewSessionState.Active) pinned.session = state.session
    return state
}
