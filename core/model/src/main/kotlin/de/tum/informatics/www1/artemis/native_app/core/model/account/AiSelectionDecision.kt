package de.tum.informatics.www1.artemis.native_app.core.model.account

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The decision of a user whether and where Artemis may process their requests with AI.
 */
@Serializable
enum class AiSelectionDecision {
    @SerialName("CLOUD_AI")
    CloudAi,

    @SerialName("LOCAL_AI")
    LocalAi,

    @SerialName("NO_AI")
    NoAi;

    val isAiEnabled: Boolean
        get() = this != NoAi
}
