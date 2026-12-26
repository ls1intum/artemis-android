package de.tum.informatics.www1.artemis.native_app.core.data.service.network

import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import kotlin.time.Instant

sealed interface AiSelectionUpdateResult {

    /**
     * @property selection what the server reports after the change, null if this version of the app does not know it.
     * @property timestamp null if the server confirmed the decision but the account could not be loaded afterwards.
     */
    data class Saved(
        val selection: AiSelectionDecision?,
        val timestamp: Instant?
    ) : AiSelectionUpdateResult

    /**
     * The server refused the change, so the previous decision is still in place.
     */
    data object Rejected : AiSelectionUpdateResult

    /**
     * No answer confirmed the change, and the server may still apply it.
     *
     * @property serverState what the server reported afterwards, null if it could not be reached.
     */
    data class Unconfirmed(val serverState: ServerState?) : AiSelectionUpdateResult {
        data class ServerState(
            val selection: AiSelectionDecision?,
            val timestamp: Instant?
        )
    }

    /**
     * The session the change belonged to is over. Its result must not be shown.
     */
    data object SessionEnded : AiSelectionUpdateResult
}
