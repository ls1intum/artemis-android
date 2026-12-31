package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Everything that is stored for one widget.
 */
internal data class CalendarWidgetState(
    val selection: CalendarWidgetSelection? = null,
    val content: CalendarWidgetContent? = null
)

/**
 * The course the user has chosen for a widget. It belongs to an account, not to a single login, so that it survives
 * an expired session.
 */
@Serializable
internal data class CalendarWidgetSelection(
    val courseId: Long,
    val courseTitle: String,
    val serverUrl: String,
    val loginName: String,
    /**
     * Differs for every choice, so that a request started before a new choice of the same course is recognised.
     */
    val revision: String
) {
    fun isOwnedBy(token: SessionToken): Boolean = serverUrl == token.serverUrl && loginName == token.loginName
}

/**
 * The outcome of loading the events, bound to the login it was loaded with.
 */
@Serializable
internal data class CalendarWidgetContent(
    val serverUrl: String,
    val loginName: String,
    val generation: Long,
    /**
     * Null if loading failed and there are no events of an earlier attempt.
     */
    val loaded: LoadedEvents?
) {
    constructor(token: SessionToken, loaded: LoadedEvents?) :
        this(token.serverUrl, token.loginName, token.generation, loaded)

    fun isLoadedBy(token: SessionToken): Boolean =
        token == SessionToken(serverUrl = serverUrl, loginName = loginName, generation = generation)
}

@Serializable
internal data class LoadedEvents(
    val loadedAt: Instant,
    val events: List<CalendarEvent>
)
