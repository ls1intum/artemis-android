package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto

import androidx.compose.runtime.Stable
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId

@Stable
interface IStandalonePost : IBasePost {
    val title: String?
    val answers: List<IAnswerPost>?
    val tags: List<String>?
    val resolved: Boolean?
    val displayPriority: DisplayPriority?

    val standalonePostId: StandalonePostId?

    /**
     * The answers from the oldest to the newest. The stored creation dates only have second precision, so answers of the
     * same second are ordered by their server id, which follows the order of creation. Answers that have not been sent yet
     * come last.
     */
    val orderedAnswerPostings: List<IAnswerPost>
        get() = answers?.sortedWith(
            compareBy<IAnswerPost> { it.creationDate }
                .thenBy(nullsLast()) { it.serverPostId }
                .thenBy { it.clientPostId }
        ) ?: emptyList()
}