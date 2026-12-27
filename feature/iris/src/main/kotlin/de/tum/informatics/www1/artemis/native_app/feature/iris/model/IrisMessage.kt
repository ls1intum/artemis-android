package de.tum.informatics.www1.artemis.native_app.feature.iris.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
enum class IrisSender {
    @SerialName("USER")
    User,

    @SerialName("LLM")
    Iris,

    @SerialName("ARTIFACT")
    Artifact,

    /** Marks a change of the lecture or exercise the chat is about. */
    @SerialName("CTXSWAP")
    ContextSwitch,

    /** Marks something Iris did, such as pointing at a slide. */
    @SerialName("COMMAND")
    Command,

    /** What Iris remembers of a long chat. */
    @SerialName("SUMMARY")
    Summary,

    @SerialName("UNKNOWN")
    Unknown
}

@Serializable
data class IrisMessage(
    val id: Long? = null,
    val sentAt: Instant? = null,
    val helpful: Boolean? = null,
    val sender: IrisSender = IrisSender.Unknown,
    @Serializable(with = IrisContentListSerializer::class)
    val content: List<IrisContent> = emptyList(),
    val messageDifferentiator: Int? = null,
    /** False for a message Iris sends while it still works on its answer. The server omits it for all others. */
    @SerialName("final")
    val isFinal: Boolean? = null
) {
    val isAnswer: Boolean
        get() = sender == IrisSender.Iris && isFinal != false

    val text: String
        get() = content.filterIsInstance<IrisContent.Text>().joinToString("\n\n") { it.markdown }

    val contextSwitch: IrisContent.ContextSwitch?
        get() = content.firstNotNullOfOrNull { it as? IrisContent.ContextSwitch }
}

/**
 * Something the server sends over the websocket while Iris works. Fields that did not change are left out.
 */
@Serializable
data class IrisFrame(
    val message: IrisMessage? = null,
    val runId: String? = null,
    val runState: IrisRunState? = null,
    val sessionTitle: String? = null,
    val citationInfo: List<IrisCitationSource> = emptyList(),
    @SerialName("final")
    val isFinal: Boolean? = null
)

@Serializable
enum class IrisRunState {
    @SerialName("RUNNING")
    Running,

    @SerialName("FINISHED")
    Finished,

    @SerialName("FAILED")
    Failed
}

@Serializable
data class IrisMessageRequest(
    val content: List<TextContent>,
    val messageDifferentiator: Int,
    val pendingContext: PendingContext? = null,
    /** Required by the server. The app has no unsaved files. */
    val uncommittedFiles: Map<String, String> = emptyMap()
) {
    @Serializable
    data class TextContent(
        val textContent: String,
        val type: String = "text"
    )

    @Serializable
    data class PendingContext(
        val mode: IrisChatMode,
        val entityId: Long
    )

    constructor(text: String, messageDifferentiator: Int, context: IrisContext?) : this(
        content = listOf(TextContent(text)),
        messageDifferentiator = messageDifferentiator,
        pendingContext = context?.let { PendingContext(it.mode, it.entityId) }
    )
}
