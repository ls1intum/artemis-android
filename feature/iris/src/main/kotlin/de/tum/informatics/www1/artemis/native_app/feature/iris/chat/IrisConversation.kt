package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisCitationSource
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisFrame
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisRunState
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSender
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSession
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * What the app knows about a chat. A pure state: every change is a function that returns the next state, because the
 * same message can arrive as an HTTP response, over the websocket and in the history, in any order.
 */
data class IrisConversation(
    val courseId: Long,
    /** In the order of the server. */
    val messages: List<IrisMessage> = emptyList(),
    val isLoaded: Boolean = false,
    val run: IrisRun = IrisRun.None,
    val title: String? = null,
    /** What the server uses for the next answer. Null until the chat is loaded. */
    val context: IrisContext? = null,
    val citationSources: Map<Long, IrisCitationSource> = emptyMap(),
    private val knownRunIds: Set<String> = emptySet(),
    /** Runs that are over, or were replaced by a newer question. What they still report does not change [run]. */
    private val pastRunIds: Set<String> = emptySet(),
    /** Increases with every live change of a message, so a history requested earlier does not overwrite it. */
    val revision: Long = 0,
    private val messageRevisions: Map<Long, Long> = emptyMap()
) {
    /** The last message that takes part in the conversation. A mark that Iris pointed at a slide does not. */
    val lastMessage: IrisMessage?
        get() = messages.lastOrNull { it.sender == IrisSender.User || it.sender == IrisSender.Iris }

    /** The message that can be sent to Iris again. The server accepts only the very last one. */
    val resendableMessageId: Long?
        get() = messages.lastOrNull()
            ?.takeIf { run == IrisRun.Failed && it.sender == IrisSender.User }
            ?.id

    fun afterHistory(session: IrisSession, requestedAtRevision: Long, now: Instant): IrisConversation {
        val live = messages.filter { message -> (messageRevisions[message.id] ?: 0) > requestedAtRevision }
        val liveIds = live.mapTo(mutableSetOf()) { it.id }
        val merged = (session.messages.filter { it.id !in liveIds } + live).inServerOrder()
        val updated = copy(
            messages = merged,
            isLoaded = true,
            title = session.title ?: title,
            citationSources = citationSources + session.citationInfo.associateBy { it.entityId }
        )
        val nextRun = updated.runAfterHistory(now)
        return updated
            .copy(
                context = when {
                    // A newer context switch arrived while the history was loading.
                    live.any { it.contextSwitch != null } -> context
                    session.entityId == null || session.mode == IrisChatMode.Unknown -> updated.switchedContext() ?: context
                    else -> IrisContext(session.mode, session.entityId).withKnownName(updated)
                },
                run = nextRun,
                pastRunIds = if (nextRun == IrisRun.None) knownRunIds else pastRunIds
            )
    }

    private fun runAfterHistory(now: Instant): IrisRun = when (run) {
        is IrisRun.Waiting -> if (isAnswered(run.questionId)) IrisRun.None else run

        IrisRun.Failed,
        IrisRun.StatusUnknown -> if (lastMessage?.isAnswer == true) IrisRun.None else run

        IrisRun.None -> {
            val last = lastMessage?.takeIf { !it.isAnswer }
            when {
                last == null -> IrisRun.None
                // Written a moment ago, for example on another device.
                last.sentAt != null && now - last.sentAt < ANSWER_TIMEOUT -> IrisRun.Waiting(lastQuestionId ?: last.id)
                else -> IrisRun.StatusUnknown
            }
        }
    }

    private val lastQuestionId: Long?
        get() = messages.lastOrNull { it.sender == IrisSender.User }?.id

    private fun isAnswered(questionId: Long?): Boolean =
        questionId != null && messages.any { it.isAnswer && it.id != null && it.id > questionId }

    /**
     * A question is on its way to the server.
     */
    fun afterAsking(): IrisConversation = copy(
        run = IrisRun.Waiting(),
        pastRunIds = knownRunIds
    )

    fun afterAskingAgain(messageId: Long): IrisConversation = copy(
        run = IrisRun.Waiting(questionId = messageId),
        pastRunIds = knownRunIds
    )

    /**
     * The server has the question. [context] is what was sent along with it, null if nothing changed.
     */
    fun afterSent(message: IrisMessage, context: IrisContext?): IrisConversation {
        val updated = withMessage(message)
        val waiting = updated.run as? IrisRun.Waiting
        return updated.copy(
            context = context ?: updated.context,
            run = when {
                waiting == null || message.id == null -> updated.run
                // The answer was faster than the response to the question.
                updated.isAnswered(message.id) -> IrisRun.None
                else -> waiting.copy(questionId = message.id)
            }
        )
    }

    fun afterRunFailed(): IrisConversation = copy(run = IrisRun.Failed, pastRunIds = knownRunIds)

    fun afterNoSignOfLife(): IrisConversation =
        if (run is IrisRun.Waiting) copy(run = IrisRun.StatusUnknown) else this

    fun afterNotAsked(): IrisConversation = if (run is IrisRun.Waiting) copy(run = IrisRun.None) else this

    fun afterFrame(frame: IrisFrame): IrisConversation {
        val message = frame.message?.let { if (frame.isFinal == false) it.copy(isFinal = false) else it }
        val withContent = (if (message == null) this else withMessage(message)).copy(
            title = frame.sessionTitle ?: title,
            citationSources = citationSources + frame.citationInfo.associateBy { it.entityId }
        )
        val updated = if (message?.contextSwitch == null) {
            withContent
        } else {
            withContent.copy(context = withContent.switchedContext() ?: context)
        }
        return when (frame.runId) {
            null -> updated.afterRunSignal(frame, message)
            in pastRunIds -> updated
            else -> updated.copy(knownRunIds = knownRunIds + frame.runId).afterRunSignal(frame, message)
        }
    }

    private fun afterRunSignal(frame: IrisFrame, message: IrisMessage?): IrisConversation {
        val waiting = run as? IrisRun.Waiting
        val isOver = message?.isAnswer == true || frame.runState == IrisRunState.Finished
        return when {
            frame.runState == IrisRunState.Failed ->
                if (run == IrisRun.None && frame.runId == null) this else afterRunFailed()

            isOver -> copy(run = IrisRun.None, pastRunIds = knownRunIds)

            // The own question comes back over the websocket.
            message?.sender == IrisSender.User ->
                if (waiting == null) this else copy(run = waiting.copy(questionId = message.id ?: waiting.questionId))

            frame.runState == IrisRunState.Running || message?.sender == IrisSender.Iris -> {
                val isExpected = waiting != null || frame.runId != null || lastMessage?.sender == IrisSender.User
                if (isExpected) copy(run = waiting ?: IrisRun.Waiting(lastQuestionId)) else this
            }

            else -> this
        }
    }

    /**
     * Replaces the message with the same id or adds a new one.
     */
    fun withMessage(message: IrisMessage): IrisConversation {
        val nextRevision = revision + 1
        val others = if (message.id == null) messages else messages.filter { it.id != message.id }
        return copy(
            messages = (others + message).inServerOrder(),
            revision = nextRevision,
            messageRevisions = if (message.id == null) messageRevisions else messageRevisions + (message.id to nextRevision)
        )
    }

    /**
     * The context after the last switch in the messages, null if there is none that says so.
     */
    private fun switchedContext(): IrisContext? {
        val switch = messages.lastOrNull { it.contextSwitch != null }?.contextSwitch ?: return null
        if (switch.transition == IrisContent.ContextSwitch.Transition.Removed) {
            return IrisContext(IrisChatMode.Course, courseId)
        }
        return if (switch.mode == null || switch.entityId == null) {
            null
        } else {
            IrisContext(switch.mode, switch.entityId, switch.name)
        }
    }

    private fun IrisContext.withKnownName(conversation: IrisConversation): IrisContext =
        copy(name = listOf(conversation.switchedContext(), context).firstOrNull { isSameAs(it) }?.name)

    companion object {
        /** How long to wait for a sign of life of a run before its state counts as unknown. */
        val ANSWER_TIMEOUT: Duration = 2.minutes

        /** The server gives increasing ids. A message without one has just been created. */
        private fun List<IrisMessage>.inServerOrder(): List<IrisMessage> = sortedBy { it.id ?: Long.MAX_VALUE }
    }
}

/**
 * The work of Iris on the last question.
 */
sealed interface IrisRun {
    data object None : IrisRun

    /**
     * @property questionId the message to be answered, null while the server has not confirmed it.
     */
    data class Waiting(val questionId: Long? = null) : IrisRun

    data object Failed : IrisRun

    /**
     * The question is unanswered, and the server does not tell whether Iris still works on it.
     */
    data object StatusUnknown : IrisRun
}
