package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisFrame
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisRunState
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSender
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSession
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class IrisConversationTest {

    private val now = Instant.parse("2026-12-01T10:00:00Z")
    private val course = IrisContext(IrisChatMode.Course, 3)
    private val lecture = IrisContext(IrisChatMode.Lecture, 11, "Lorem")
    private val empty = IrisConversation(courseId = 3)

    private fun question(id: Long, sentAt: Instant = now) =
        IrisMessage(id = id, sentAt = sentAt, sender = IrisSender.User, content = listOf(IrisContent.Text("Q$id")))

    private fun answer(id: Long, isFinal: Boolean? = null) =
        IrisMessage(id = id, sentAt = now, sender = IrisSender.Iris, content = listOf(IrisContent.Text("A$id")), isFinal = isFinal)

    private fun switchTo(id: Long, context: IrisContext) = IrisMessage(
        id = id,
        sender = IrisSender.ContextSwitch,
        content = listOf(
            IrisContent.ContextSwitch(
                IrisContent.ContextSwitch.Transition.Changed,
                context.mode,
                context.entityId,
                context.name
            )
        )
    )

    private fun history(vararg messages: IrisMessage) =
        IrisSession(id = 1, mode = IrisChatMode.Course, entityId = 3, messages = messages.toList())

    private fun asked(id: Long = 1, runId: String? = "run") = empty
        .afterAsking()
        .afterSent(question(id), null)
        .let { if (runId == null) it else it.afterFrame(IrisFrame(runId = runId, runState = IrisRunState.Running)) }

    private val IrisConversation.ids get() = messages.map { it.id }

    @Test
    fun `an answer ends the wait and is shown once although it arrives twice`() {
        val answered = asked()
            .afterFrame(IrisFrame(message = answer(2), runId = "run"))
            .afterHistory(history(question(1), answer(2)), requestedAtRevision = 0, now = now)

        assertEquals(IrisRun.None, answered.run)
        assertEquals(listOf<Long?>(1, 2), answered.ids)
    }

    @Test
    fun `an intermediate message keeps waiting`() {
        val byFrame = asked().afterFrame(IrisFrame(message = answer(2), runId = "run", isFinal = false))
        val byMessage = asked().afterFrame(IrisFrame(message = answer(2, isFinal = false), runId = "run"))

        assertEquals(IrisRun.Waiting(1), byFrame.run)
        assertEquals(IrisRun.Waiting(1), byMessage.run)
        assertEquals(false, byFrame.messages.last().isAnswer)
    }

    @Test
    fun `an intermediate message in the history keeps waiting`() {
        val loaded = asked().let {
            it.afterHistory(history(question(1), answer(2, isFinal = false)), it.revision, now)
        }

        assertEquals(IrisRun.Waiting(1), loaded.run)
    }

    @Test
    fun `a failed run ends the wait and allows to ask again`() {
        val failed = asked().afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Failed))

        assertEquals(IrisRun.Failed, failed.run)
        assertEquals(1L, failed.resendableMessageId)
        assertEquals(IrisRun.Waiting(1), failed.afterAskingAgain(1).run)
    }

    @Test
    fun `a run that fails after an intermediate message cannot be repeated`() {
        val failed = asked()
            .afterFrame(IrisFrame(message = answer(2, isFinal = false), runId = "run"))
            .afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Failed))

        assertEquals(IrisRun.Failed, failed.run)
        assertNull(failed.resendableMessageId)
    }

    @Test
    fun `a finished run without a message ends the wait`() {
        val finished = asked().afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Finished))

        assertEquals(IrisRun.None, finished.run)
        // Its answer may still follow.
        assertEquals(listOf<Long?>(1, 2), finished.afterFrame(IrisFrame(message = answer(2), runId = "run")).ids)
    }

    @Test
    fun `an answer that is faster than the response to the question ends the wait`() {
        val answered = empty
            .afterAsking()
            .afterFrame(IrisFrame(message = answer(2), runId = "run"))
            .afterSent(question(1), null)

        assertEquals(IrisRun.None, answered.run)
        assertEquals(listOf<Long?>(1, 2), answered.ids)
    }

    @Test
    fun `an old run does not change the state of the next question`() {
        val askedAgain = asked()
            .afterAsking()
            .afterSent(question(3), null)

        assertEquals(
            IrisRun.Waiting(3),
            askedAgain.afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Failed)).run
        )
        val lateAnswer = askedAgain.afterFrame(IrisFrame(message = answer(2), runId = "run"))
        assertEquals(IrisRun.Waiting(3), lateAnswer.run)
        assertEquals(listOf<Long?>(1, 2, 3), lateAnswer.ids)
    }

    @Test
    fun `a history loaded while the question is sent does not end the wait`() {
        val waiting = empty.afterAsking()
            .afterHistory(history(question(1), answer(2)), requestedAtRevision = 0, now = now)

        assertEquals(IrisRun.Waiting(), waiting.run)
    }

    @Test
    fun `an answer missed while disconnected is found in the history`() {
        val waiting = asked()
        val loaded = waiting.afterHistory(history(question(1), answer(2)), waiting.revision, now)

        assertEquals(IrisRun.None, loaded.run)
    }

    @Test
    fun `a history requested before a live message does not remove it`() {
        val before = empty.afterHistory(history(question(1)), 0, now)
        val live = before.afterFrame(IrisFrame(message = answer(2), runId = "run"))

        assertEquals(listOf<Long?>(1, 2), live.afterHistory(history(question(1)), before.revision, now).ids)
        // A later history knows better.
        assertEquals(listOf<Long?>(1), live.afterHistory(history(question(1)), live.revision, now).ids)
    }

    @Test
    fun `an unanswered question is waited for only if it is recent`() {
        val recent = empty.afterHistory(history(question(1, now - 5.seconds)), 0, now)
        val old = empty.afterHistory(history(question(1, now - 1.hours)), 0, now)

        assertEquals(IrisRun.Waiting(1), recent.run)
        assertEquals(IrisRun.StatusUnknown, old.run)
        assertEquals(IrisRun.None, empty.afterHistory(history(question(1), answer(2)), 0, now).run)
    }

    @Test
    fun `a chat reopened after an intermediate message is not answered yet`() {
        val recent = empty.afterHistory(history(question(1), answer(2, isFinal = false)), 0, now)
        val old = empty.afterHistory(history(question(1), answer(2, isFinal = false)), 0, now + 1.hours)

        assertEquals(IrisRun.Waiting(1), recent.run)
        assertEquals(IrisRun.StatusUnknown, old.run)
    }

    @Test
    fun `a late status of a run whose answer came with the history changes nothing`() {
        val waiting = asked()
        val loaded = waiting.afterHistory(history(question(1), answer(2)), waiting.revision, now)

        assertEquals(IrisRun.None, loaded.afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Running)).run)
        assertEquals(IrisRun.None, loaded.afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Failed)).run)
    }

    @Test
    fun `a run whose state became unknown does not end the wait for the next question`() {
        val next = asked().afterNoSignOfLife().afterAsking().afterSent(question(3), null)

        assertEquals(IrisRun.Waiting(3), next.afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Failed)).run)
    }

    @Test
    fun `a run never seen before does not reopen an answered chat`() {
        val answered = empty.afterHistory(history(question(1), answer(2)), 0, now)

        IrisRunState.entries.forEach { state ->
            assertEquals(IrisRun.None, answered.afterFrame(IrisFrame(runId = "run", runState = state)).run)
        }
    }

    @Test
    fun `a failed run without id does not go on`() {
        val failed = asked().afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Failed))

        assertEquals(IrisRun.Failed, failed.afterFrame(IrisFrame(runState = IrisRunState.Running)).run)
        assertEquals(IrisRun.Waiting(1), failed.afterFrame(IrisFrame(runId = "other", runState = IrisRunState.Running)).run)
        assertEquals(IrisRun.None, failed.afterFrame(IrisFrame(message = answer(2))).run)
    }

    @Test
    fun `a late intermediate frame does not take back a complete answer`() {
        val answered = asked().afterFrame(IrisFrame(message = answer(2), runId = "run"))

        val late = answered.afterFrame(IrisFrame(message = answer(2, isFinal = false), runId = "run"))
        val reloaded = late.afterHistory(history(question(1), answer(2)), answered.revision, now)

        assertEquals(true, late.messages.last().isAnswer)
        assertEquals(IrisRun.None, reloaded.run)
    }

    @Test
    fun `a question asked on another device is waited for`() {
        val answered = empty.afterHistory(history(question(1), answer(2)), 0, now)

        val early = answered.afterFrame(IrisFrame(runId = "other", runState = IrisRunState.Running))
        val waiting = early.afterFrame(IrisFrame(message = question(3)))

        assertEquals(IrisRun.Waiting(3), waiting.run)
        assertEquals(IrisRun.Waiting(3), waiting.afterHistory(history(question(1), answer(2), question(3)), 0, now).run)
        assertEquals(IrisRun.None, waiting.afterFrame(IrisFrame(message = answer(4), runId = "next")).run)
    }

    @Test
    fun `the status of a run can arrive before the question asked on another device`() {
        listOf(empty.afterHistory(history(), 0, now), empty.afterHistory(history(question(1), answer(2)), 0, now)).forEach { chat ->
            val early = chat.afterFrame(IrisFrame(runId = "other", runState = IrisRunState.Running))
            val waiting = early.afterHistory(history(*chat.messages.toTypedArray()), early.revision, now)
                .afterFrame(IrisFrame(message = question(3), runId = "other"))

            assertEquals(IrisRun.Waiting(3), waiting.run)
            assertEquals(IrisRun.Failed, waiting.afterFrame(IrisFrame(runId = "other", runState = IrisRunState.Failed)).run)
            assertEquals(IrisRun.None, waiting.afterFrame(IrisFrame(message = answer(4), runId = "other")).run)
        }
    }

    @Test
    fun `a question asked on another device replaces the one that is waited for`() {
        val waiting = asked()
            .afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Running))
            .afterFrame(IrisFrame(message = question(3), runId = "other"))

        assertEquals(IrisRun.Waiting(3), waiting.afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Failed)).run)
        assertEquals(IrisRun.Failed, waiting.afterFrame(IrisFrame(runId = "other", runState = IrisRunState.Failed)).run)
    }

    @Test
    fun `an unfinished message without run does not reopen a failed run`() {
        val failed = asked().afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Failed))

        assertEquals(IrisRun.Failed, failed.afterFrame(IrisFrame(message = answer(2), isFinal = false)).run)
    }

    @Test
    fun `an unnamed run does not end the wait for a question the server has not confirmed`() {
        val asking = asked().afterFrame(IrisFrame(message = answer(2), runId = "run")).afterAsking()

        assertEquals(IrisRun.Waiting(), asking.afterFrame(IrisFrame(runState = IrisRunState.Finished)).run)
        assertEquals(IrisRun.Waiting(), asking.afterFrame(IrisFrame(runState = IrisRunState.Failed)).run)
    }

    @Test
    fun `a history requested before the context was sent does not bring the old one back`() {
        val loaded = empty.afterHistory(history(), 0, now)

        val sent = loaded.afterAsking().afterSent(question(1), lecture)
        val reloaded = sent.afterHistory(history(), loaded.revision, now)

        assertEquals(lecture, reloaded.context)
    }

    @Test
    fun `a summary is not part of the chat`() {
        val failed = asked().afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Failed))

        val summarised = failed.afterFrame(IrisFrame(message = IrisMessage(id = 2, sender = IrisSender.Summary)))

        assertEquals(listOf<Long?>(1), summarised.ids)
        assertEquals(1, summarised.resendableMessageId)
    }

    @Test
    fun `a run without a sign of life has an unknown state until it reports again`() {
        val unknown = asked().afterNoSignOfLife()

        assertEquals(IrisRun.StatusUnknown, unknown.run)
        assertNull(unknown.resendableMessageId)
        assertEquals(
            IrisRun.Waiting(1),
            unknown.afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Running)).run
        )
        assertEquals(IrisRun.None, unknown.afterFrame(IrisFrame(message = answer(2), runId = "run")).run)
    }

    @Test
    fun `after a refused question the previous one can still be answered`() {
        val unknown = asked().afterNoSignOfLife()
        val refused = unknown.afterAsking().afterNotAsked(unknown)
        val answered = IrisFrame(message = answer(2), runId = "run")

        assertEquals(IrisRun.StatusUnknown, refused.run)
        assertEquals(IrisRun.None, refused.afterFrame(answered).run)
        assertEquals(IrisRun.None, unknown.afterAsking().afterFrame(answered).afterNotAsked(unknown).run)
    }

    @Test
    fun `a late status after the answer does not start waiting again`() {
        val answered = asked().afterFrame(IrisFrame(message = answer(2), runId = "run"))

        assertEquals(
            IrisRun.None,
            answered.afterFrame(IrisFrame(runId = "run", runState = IrisRunState.Running)).run
        )
        assertEquals(IrisRun.None, answered.afterFrame(IrisFrame(runState = IrisRunState.Running)).run)
    }

    @Test
    fun `the context follows the message that carried it and the switches of the server`() {
        val loaded = empty.afterHistory(history(), 0, now)
        assertEquals(course, loaded.context)

        val sent = loaded.afterAsking().afterSent(question(2), lecture)
        assertEquals(lecture, sent.context)

        val exercise = IrisContext(IrisChatMode.TextExercise, 7, "Ipsum")
        assertEquals(exercise, sent.afterFrame(IrisFrame(message = switchTo(3, exercise))).context)
    }

    @Test
    fun `the name of the context comes from the last switch`() {
        val session = IrisSession(
            id = 1,
            mode = IrisChatMode.Lecture,
            entityId = 11,
            messages = listOf(switchTo(1, lecture), question(2), answer(3))
        )

        assertEquals(lecture, empty.afterHistory(session, 0, now).context)
    }
}
