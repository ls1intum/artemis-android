package de.tum.informatics.www1.artemis.native_app.feature.quiz

import androidx.lifecycle.SavedStateHandle
import de.tum.informatics.www1.artemis.native_app.core.common.offsetBy
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ParticipationService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ServerTimeService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.MultipleChoiceQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.QuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.ShortAnswerQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.QuizSubmission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Submission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.quiz.DragAndDropSubmittedAnswer
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.quiz.MultipleChoiceSubmittedAnswer
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.QuizParticipationViewModel
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.QuizParticipationViewModel.SubmissionProgress
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.QuizQuestionData
import de.tum.informatics.www1.artemis.native_app.feature.quiz.service.QuizExerciseService
import de.tum.informatics.www1.artemis.native_app.feature.quiz.service.QuizParticipationService
import de.tum.informatics.www1.artemis.native_app.feature.quiz.view_result.QuizReviewAttempt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import org.hildan.krossbow.stomp.StompReceipt
import org.hildan.krossbow.stomp.headers.StompSendHeaders
import org.junit.After
import org.junit.Assert.*
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class QuizInitialAutosaveTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun `first editable answer is retained and autosaved without another edit`() = runTest(dispatcher) {
        val fixture = Fixture(this)
        val model = fixture.model()
        // A student can answer as soon as the question becomes editable, before other queued collectors run.
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.quizQuestionsWithData.filterSuccess().first().single().mc()
                .onRequestChangeAnswerOptionSelectionState(102, true)
        }
        runCurrent()
        assertEquals(listOf(listOf(102L)), fixture.saves.map(::selected))
        assertEquals(true, model.quizQuestionsWithData.value.orThrow().single().mc().optionSelectionMapping[102])
    }

    @Test fun `first editable question restores server answers before accepting another selection`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        val model = fixture.model()
        var firstSelection: Map<Long, Boolean>? = null
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            val question = model.quizQuestionsWithData.filterSuccess().first().single().mc()
            firstSelection = question.optionSelectionMapping
            question.onRequestChangeAnswerOptionSelectionState(102, true)
        }
        runCurrent()
        assertEquals(mapOf(101L to true), firstSelection)
        assertEquals(listOf(listOf(101L, 102L)), fixture.saves.map(::selected))
    }

    @Test fun `a device clock that is ahead does not end a live quiz`() = runTest(dispatcher) {
        // The server has just started the quiz of ten minutes, the device is eleven minutes ahead
        val model = Fixture(this, serverOffset = (-11).minutes).model()
        runCurrent()
        assertFalse(model.quizEndedStatus.first())
    }

    @Test fun `a live quiz does not end before the server time is known`() = runTest(dispatcher) {
        // The device is eleven minutes ahead, and the server does not answer yet
        val fixture = Fixture(this, serverOffset = (-11).minutes)
        fixture.isServerTimeKnown.value = false
        val model = fixture.model()
        runCurrent()
        assertFalse(model.quizEndedStatus.first())
        assertNull(model.quizClock.first())
        fixture.isServerTimeKnown.value = true
        runCurrent()
        assertFalse(model.quizEndedStatus.first())
        assertNotNull(model.quizClock.first())
    }

    @Test fun `a device clock that is behind does not extend a live quiz`() = runTest(dispatcher) {
        // The quiz of ten minutes has started eleven minutes ago, on the device it has not started yet
        val model = Fixture(this, serverOffset = 11.minutes, startedAgo = 11.minutes).model()
        runCurrent()
        assertTrue(model.quizEndedStatus.first())
    }

    @Test fun `a wrong device clock does not change the working time of a practice quiz`() = runTest(dispatcher) {
        val model = Fixture(this, serverOffset = 11.minutes).model(QuizType.Practice)
        runCurrent()
        assertFalse(model.quizEndedStatus.first())
        val remaining = model.endDate.first() - model.quizClock.first()!!.now()
        assertTrue("Remaining time is $remaining", remaining > 9.minutes && remaining <= 10.minutes)
    }

    @Test fun `untouched restored answers are not autosaved`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.quizQuestionsWithData.collect {}
        }
        runCurrent()
        advanceTimeBy(31.seconds)
        runCurrent()
        assertEquals(mapOf(101L to true), model.quizQuestionsWithData.value.orThrow().single().mc().optionSelectionMapping)
        assertTrue(fixture.saves.isEmpty())
    }

    @Test fun `returning to restored answers is saved after the autosave interval`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        runCurrent()
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(101, false)
        runCurrent()
        assertEquals(listOf(emptyList<Long>()), fixture.saves.map(::selected))
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(101, true)
        runCurrent()
        assertEquals(1, fixture.saves.size)
        advanceTimeBy(30.seconds)
        runCurrent()
        assertEquals(listOf(emptyList<Long>(), listOf(101L)), fixture.saves.map(::selected))
    }

    @Test fun `an item that is moved to another location is saved only there`() = runTest(dispatcher) {
        val question = DragAndDropQuizQuestion(
            id = 8,
            dragItems = listOf(DragAndDropQuizQuestion.DragItem(id = 501), DragAndDropQuizQuestion.DragItem(id = 502)),
            dropLocations = listOf(DragAndDropQuizQuestion.DropLocation(id = 91), DragAndDropQuizQuestion.DropLocation(id = 92)),
        )
        val fixture = Fixture(this, additionalQuestions = listOf(question))
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        runCurrent()
        fun put(item: Long, location: Long) {
            model.quizQuestionsWithData.value.orThrow().filterIsInstance<QuizQuestionData.DragAndDropData.Editable>().single()
                .onDragItemIntoDropLocation(item, location)
            runCurrent()
            advanceTimeBy(30.seconds)
            runCurrent()
        }

        put(501, 91)
        put(501, 92)
        put(502, 92)

        assertEquals(
            listOf(mapOf(91L to 501L), mapOf(92L to 501L), mapOf(92L to 502L)),
            fixture.saves.map { submission ->
                submission.submittedAnswers.filterIsInstance<DragAndDropSubmittedAnswer>().single().mappings
                    .associate { it.dropLocation?.id to it.dragItem?.id }
            }
        )
    }

    @Test fun `an answer that was removed again does not count as answered`() = runTest(dispatcher) {
        val fixture = Fixture(this, additionalQuestions = listOf(ShortAnswerQuizQuestion(id = 8)))
        val model = fixture.model()
        val isComplete = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.haveAllQuestionsBeenAnswered.collect { isComplete += it } }
        runCurrent()
        fun select(isSelected: Boolean) {
            model.quizQuestionsWithData.value.orThrow().filterIsInstance<QuizQuestionData.MultipleChoiceData.Editable>().single()
                .onRequestChangeAnswerOptionSelectionState(101, isSelected)
            runCurrent()
        }
        fun type(text: String) {
            model.quizQuestionsWithData.value.orThrow().filterIsInstance<QuizQuestionData.ShortAnswerData.Editable>().single()
                .onUpdateSolutionText(1, text)
            runCurrent()
        }

        select(true)
        type("binary search")
        assertTrue(isComplete.last())

        type(" ")
        assertFalse(isComplete.last())

        type("binary search")
        select(false)
        assertFalse(isComplete.last())
    }

    @Test fun `explicit retry preserves first answer and bypasses the autosave interval`() = runTest(dispatcher) {
        val fixture = Fixture(this)
        fixture.saveFailure = true
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.quizQuestionsWithData.filterSuccess().first().single().mc()
                .onRequestChangeAnswerOptionSelectionState(102, true)
        }
        runCurrent()
        assertEquals(listOf(listOf(102L)), fixture.saves.map(::selected))
        assertTrue(model.latestSavedSubmission.first().isFailure)
        fixture.saveFailure = false
        model.requestSaveSubmission()
        runCurrent()
        assertEquals(listOf(listOf(102L), listOf(102L)), fixture.saves.map(::selected))
        assertTrue(model.latestSavedSubmission.first().isSuccess)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test fun `an answer that is not saved yet is saved before leaving`() = runTest(dispatcher) {
        val fixture = Fixture(this)
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        runCurrent()
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(101, true)
        runCurrent()
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(102, true)
        runCurrent()
        assertEquals(listOf(listOf(101L)), fixture.saves.map(::selected))
        val saved = model.saveUnsavedAnswers()
        runCurrent()
        assertTrue(saved.await())
        assertEquals(listOf(listOf(101L), listOf(101L, 102L)), fixture.saves.map(::selected))
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test fun `leaving without unsaved answers sends nothing`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        runCurrent()
        val untouched = model.saveUnsavedAnswers()
        runCurrent()
        assertTrue(untouched.await())
        assertTrue(fixture.saves.isEmpty())
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(102, true)
        runCurrent()
        val alreadySaved = model.saveUnsavedAnswers()
        runCurrent()
        assertTrue(alreadySaved.await())
        assertEquals(1, fixture.saves.size)
    }

    @Test fun `leaving waits for a running save and then saves the latest answer`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        fixture.blockedSave = CompletableDeferred()
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        runCurrent()
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(101, false)
        runCurrent()
        // Back to the restored answer, while the server is about to store the other one
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(101, true)
        val saved = model.saveUnsavedAnswers()
        runCurrent()
        assertFalse(saved.isCompleted)
        fixture.blockedSave!!.complete(Unit)
        runCurrent()
        assertTrue(saved.await())
        assertEquals(listOf(emptyList<Long>(), listOf(101L)), fixture.saves.map(::selected))
    }

    @Test fun `answers that cannot be saved before leaving are reported`() = runTest(dispatcher) {
        val fixture = Fixture(this)
        fixture.saveFailure = true
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        runCurrent()
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(101, true)
        runCurrent()
        val saved = model.saveUnsavedAnswers()
        runCurrent()
        assertFalse(saved.await())
        assertEquals(2, fixture.saves.size)
    }

    @Test fun `practice remains editable and submits its first answer without live autosave`() = runTest(dispatcher) {
        val fixture = Fixture(this)
        val model = fixture.model(QuizType.Practice)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.quizQuestionsWithData.filterSuccess().first().single().mc()
                .onRequestChangeAnswerOptionSelectionState(102, true)
        }
        runCurrent()
        assertEquals(true, model.quizQuestionsWithData.value.orThrow().single().mc().optionSelectionMapping[102])
        assertTrue(fixture.saves.isEmpty())
        val submitted = model.submit()
        runCurrent()
        assertTrue(submitted.await())
        assertEquals(listOf(listOf(102L)), fixture.submits.map(::selected))
    }

    @Test fun `submit before question hydration sends the restored server answers`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        val model = fixture.model()
        val submitted = model.submit()
        runCurrent()
        assertTrue(submitted.await())
        assertEquals(listOf(listOf(101L)), fixture.submits.map(::selected))
        assertTrue(fixture.saves.isEmpty())
    }

    @Test fun `submit while restoration is queued sends the restored answers`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        val queue = QueuedDispatcher()
        val model = fixture.model(context = backgroundScope.coroutineContext + queue)
        // The exercise enables Submit before its independently scheduled answer restoration completes.
        var steps = 0
        while (model.quizExerciseDataState.value !is de.tum.informatics.www1.artemis.native_app.core.data.DataState.Success) {
            check(steps++ < 1000 && queue.runFirst()) { "Exercise did not load" }
        }
        val submitted = model.submit()
        // Let the newly requested submit and its dependencies run ahead of older queued work.
        while (!submitted.isCompleted) {
            check(steps++ < 2000 && queue.runLast()) { "Submission did not complete" }
        }
        assertTrue(submitted.await())
        assertEquals(listOf(listOf(101L)), fixture.submits.map(::selected))
    }

    @Test fun `failed final submission remains retryable and successful submission is sent only once`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        fixture.submitFailure = true
        val model = fixture.model()
        val failed = model.submit()
        runCurrent()
        assertFalse(failed.await())
        fixture.submitFailure = false
        val retried = model.submit()
        runCurrent()
        assertTrue(retried.await())
        val alreadySubmitted = model.submit()
        runCurrent()
        assertTrue(alreadySubmitted.await())
        assertEquals(listOf(listOf(101L), listOf(101L)), fixture.submits.map(::selected))
    }

    @Test fun `submit waits for autosave then reads the latest answer and prevents later saves`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        fixture.blockedSave = CompletableDeferred()
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        runCurrent()
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(101, false)
        runCurrent()
        assertEquals(listOf(emptyList<Long>()), fixture.saves.map(::selected))
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(101, true)
        val submitted = model.submit()
        runCurrent()
        assertTrue(fixture.submits.isEmpty())
        assertFalse(submitted.isCompleted)
        fixture.blockedSave!!.complete(Unit)
        runCurrent()
        assertTrue(submitted.await())
        assertEquals(listOf(listOf(101L)), fixture.submits.map(::selected))
        advanceTimeBy(31.seconds)
        runCurrent()
        assertEquals(1, fixture.saves.size)
    }

    @Test fun `the end of another quiz of the course does not end this quiz`() = runTest(dispatcher) {
        val fixture = Fixture(this)
        val model = fixture.model()
        runCurrent()
        fixture.quizzesOfCourse.emit(
            QuizExercise(
                id = 43,
                duration = 60,
                dueDate = Clock.System.now() - 60.seconds,
                quizBatches = listOf(QuizExercise.QuizBatch(id = 2, started = true, ended = true, startTime = Clock.System.now() - 120.seconds)),
            )
        )
        runCurrent()
        assertFalse(model.quizEndedStatus.first())
    }

    @Test fun `another planned quiz of the course does not lead to the waiting screen`() = runTest(dispatcher) {
        val fixture = Fixture(this)
        val model = fixture.model()
        runCurrent()
        fixture.quizzesOfCourse.emit(QuizExercise(id = 43, duration = 60, quizBatches = listOf(QuizExercise.QuizBatch(id = 2, started = false))))
        runCurrent()
        assertFalse(model.waitingForQuizStart.first())
    }

    @Test fun `the announced end of this quiz still ends it`() = runTest(dispatcher) {
        val fixture = Fixture(this)
        val model = fixture.model()
        runCurrent()
        fixture.quizzesOfCourse.emit(QuizExercise(id = 42, duration = 600, dueDate = Clock.System.now() - 60.seconds))
        runCurrent()
        assertTrue(model.quizEndedStatus.first())
    }

    @Test fun `the waiting screen loads the quiz again when the connection is back`() = runTest(dispatcher) {
        val fixture = Fixture(this, isStarted = false)
        val model = fixture.model()
        runCurrent()
        assertTrue(model.waitingForQuizStart.first())
        val requestsBefore = fixture.participationRequests
        fixture.connection.value = WebsocketProvider.WebsocketConnectionState.WithSession(false)
        runCurrent()
        assertEquals(requestsBefore + 1, fixture.participationRequests)
        fixture.connection.value = WebsocketProvider.WebsocketConnectionState.WithSession(true)
        runCurrent()
        assertEquals(requestsBefore + 2, fixture.participationRequests)
    }

    @Test fun `the waiting screen loads the quiz again when the first connection was late`() = runTest(dispatcher) {
        val fixture = Fixture(this, isStarted = false)
        fixture.connection.value = WebsocketProvider.WebsocketConnectionState.Empty
        fixture.model()
        runCurrent()
        assertEquals(1, fixture.participationRequests)
        fixture.connection.value = WebsocketProvider.WebsocketConnectionState.WithSession(true)
        runCurrent()
        assertEquals(2, fixture.participationRequests)
    }

    @Test fun `a start missed before the connection is noticed although the quiz was loaded late`() = runTest(dispatcher) {
        val fixture = Fixture(this, isStarted = false)
        fixture.blockedParticipation = CompletableDeferred()
        fixture.connection.value = WebsocketProvider.WebsocketConnectionState.Empty
        fixture.model()
        runCurrent()
        fixture.connection.value = WebsocketProvider.WebsocketConnectionState.WithSession(true)
        runCurrent()
        assertEquals(1, fixture.participationRequests)
        fixture.blockedParticipation!!.complete(Unit)
        runCurrent()
        // Loaded once more, but not over and over again
        assertEquals(2, fixture.participationRequests)
    }

    @Test fun `a live quiz of every mode ends as submitted after submitting it`() = runTest(dispatcher) {
        QuizExercise.QuizMode.entries.forEach { mode ->
            val model = Fixture(this, restoredOptions = listOf(101), quizMode = mode).model()
            runCurrent()
            assertFalse("$mode", model.hasSubmitted.first())
            assertFalse("$mode", model.quizEndedStatus.first())
            model.submit()
            runCurrent()
            assertTrue("$mode", model.hasSubmitted.first())
            assertTrue("$mode", model.quizEndedStatus.first())
        }
    }

    @Test fun `a live quiz of every mode ends without a submission when its time is over`() = runTest(dispatcher) {
        QuizExercise.QuizMode.entries.forEach { mode ->
            val model = Fixture(this, restoredOptions = listOf(101), startedAgo = 11.minutes, quizMode = mode).model()
            runCurrent()
            assertTrue("$mode", model.quizEndedStatus.first())
            assertFalse("$mode", model.hasSubmitted.first())
        }
    }

    @Test fun `a submitted live quiz is opened again with its answers and as submitted`() = runTest(dispatcher) {
        val model = Fixture(this, restoredOptions = listOf(101), isSubmitted = true).model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        runCurrent()
        assertTrue(model.quizEndedStatus.first())
        assertTrue(model.hasSubmitted.first())
        assertEquals(mapOf(101L to true), model.quizQuestionsWithData.value.orThrow().single().mc().optionSelectionMapping)
    }

    @Test fun `a practice quiz counts as submitted once the server has it`() = runTest(dispatcher) {
        val fixture = Fixture(this)
        fixture.submitFailure = true
        val model = fixture.model(QuizType.Practice)
        runCurrent()
        model.submit()
        runCurrent()
        assertFalse(model.hasSubmitted.first())
        fixture.submitFailure = false
        model.submit()
        runCurrent()
        assertTrue(model.hasSubmitted.first())
    }

    @Test fun `answers cannot be changed while they are submitted and stay as submitted`() = runTest(dispatcher) {
        listOf(QuizType.Live, QuizType.Practice).forEach { type ->
            val fixture = Fixture(this, restoredOptions = listOf(101))
            val upload = CompletableDeferred<Unit>()
            fixture.blockedSubmit = upload
            val model = fixture.model(type)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
            runCurrent()
            val answers = { model.quizQuestionsWithData.value.orThrow().single().mc() }
            answers().onRequestChangeAnswerOptionSelectionState(101, true)
            runCurrent()
            model.submit()
            // The screen may be created again now, e.g. after a rotation, and does not know the returned submission.
            answers().onRequestChangeAnswerOptionSelectionState(102, true)
            runCurrent()
            answers().onRequestChangeAnswerOptionSelectionState(102, true)
            runCurrent()
            assertEquals("$type", mapOf(101L to true), answers().optionSelectionMapping)
            upload.complete(Unit)
            runCurrent()
            answers().onRequestChangeAnswerOptionSelectionState(102, true)
            runCurrent()
            assertTrue("$type", model.quizEndedStatus.first())
            assertEquals("$type", mapOf(101L to true), answers().optionSelectionMapping)
            assertEquals("$type", listOf(listOf(101L)), fixture.submits.map(::selected))
        }
    }

    @Test fun `the progress of a submission outlives the screen and a failure allows to edit and retry`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        val upload = CompletableDeferred<Unit>()
        fixture.blockedSubmit = upload
        fixture.submitFailure = true
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        runCurrent()
        val first = model.submit()
        runCurrent()
        assertEquals(SubmissionProgress.Submitting, model.submissionProgress.value)
        assertSame(first, model.submit())
        upload.complete(Unit)
        runCurrent()
        assertEquals(SubmissionProgress.Failed, model.submissionProgress.value)
        assertTrue("A failed submission must not trigger a save", fixture.saves.isEmpty())
        model.onSubmissionFailureShown()
        assertEquals(SubmissionProgress.Idle, model.submissionProgress.value)

        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(102, true)
        runCurrent()
        fixture.submitFailure = false
        model.submit()
        runCurrent()
        assertEquals(listOf(listOf(101L), listOf(101L, 102L)), fixture.submits.map(::selected))
        assertEquals(SubmissionProgress.Idle, model.submissionProgress.value)
        assertTrue(model.hasSubmitted.first())
    }

    @Test fun `a cancelled submission allows to edit and submit again`() = runTest(dispatcher) {
        val fixture = Fixture(this, restoredOptions = listOf(101))
        fixture.blockedSubmit = CompletableDeferred()
        val model = fixture.model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.quizQuestionsWithData.collect {} }
        runCurrent()
        model.submit()
        runCurrent()
        model.cancelSubmission()
        assertEquals(SubmissionProgress.Idle, model.submissionProgress.value)
        runCurrent()
        model.quizQuestionsWithData.value.orThrow().single().mc().onRequestChangeAnswerOptionSelectionState(102, true)
        fixture.blockedSubmit = null
        model.submit()
        runCurrent()
        assertEquals(listOf(101L, 102L), selected(fixture.submits.last()))
        assertTrue(model.hasSubmitted.first())
    }

    private fun QuizQuestionData<*>.mc() = this as QuizQuestionData.MultipleChoiceData.Editable
    private fun selected(submission: QuizSubmission): List<Long> = submission.submittedAnswers
        .filterIsInstance<MultipleChoiceSubmittedAnswer>().single().selectedOptions.map { it.id }

    private class QueuedDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { tasks.addLast(block) }
        fun runFirst(): Boolean = tasks.removeFirstOrNull()?.let { it.run(); true } ?: false
        fun runLast(): Boolean = tasks.removeLastOrNull()?.let { it.run(); true } ?: false
    }

    private class Fixture(private val scope: TestScope, restoredOptions: List<Long> = emptyList(), isStarted: Boolean = true, serverOffset: Duration = Duration.ZERO, startedAgo: Duration = Duration.ZERO, quizMode: QuizExercise.QuizMode = QuizExercise.QuizMode.INDIVIDUAL, isSubmitted: Boolean = false, additionalQuestions: List<QuizQuestion> = emptyList()) {
        val quizzesOfCourse = MutableSharedFlow<QuizExercise>()
        val connection = MutableStateFlow<WebsocketProvider.WebsocketConnectionState>(WebsocketProvider.WebsocketConnectionState.WithSession(true))
        var participationRequests = 0
        var blockedParticipation: CompletableDeferred<Unit>? = null
        private val now = Clock.System.now() + serverOffset
        private val session = ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "student")
        private val question = MultipleChoiceQuizQuestion(
            id = 7, singleChoice = false, randomizeOrder = false,
            answerOptions = listOf(
                MultipleChoiceQuizQuestion.AnswerOption(id = 101),
                MultipleChoiceQuizQuestion.AnswerOption(id = 102),
            ),
        )
        private val quiz = QuizExercise(
            id = 42, duration = 600, quizMode = quizMode, quizQuestions = listOf(question) + additionalQuestions,
            quizBatches = listOf(QuizExercise.QuizBatch(id = 1, started = isStarted, startTime = (now - startedAgo).takeIf { isStarted })),
        )
        private val participation = StudentParticipation.StudentParticipationImpl(
            id = 9, initializationState = Participation.InitializationState.INITIALIZED,
            exercise = quiz,
            submissions = listOf(QuizSubmission(id = 3, submitted = isSubmitted, submittedAnswers = listOf(
                MultipleChoiceSubmittedAnswer(
                    quizQuestion = question,
                    selectedOptions = question.answerOptions.filter { it.id in restoredOptions },
                ),
            ))),
        )
        val isServerTimeKnown = MutableStateFlow(true)
        val saves = mutableListOf<QuizSubmission>()
        var saveFailure = false
        var submitFailure = false
        var blockedSave: CompletableDeferred<Unit>? = null
        var blockedSubmit: CompletableDeferred<Unit>? = null
        val submits = mutableListOf<QuizSubmission>()
        private val uploads = object : QuizParticipationService {
            override suspend fun saveForLiveMode(submission: QuizSubmission, exerciseId: Long, serverUrl: String, authToken: String): NetworkResponse<Submission> {
                saves += submission
                blockedSave?.await()
                return if (saveFailure) NetworkResponse.Failure(IOException("offline")) else NetworkResponse.Response(submission)
            }
            override suspend fun submitForLiveMode(submission: QuizSubmission, exerciseId: Long, serverUrl: String, authToken: String): NetworkResponse<Submission> {
                submits += submission
                blockedSubmit?.await()
                return if (submitFailure) NetworkResponse.Failure(IOException("offline")) else NetworkResponse.Response(submission)
            }
            override suspend fun submitForPractice(submission: QuizSubmission, exerciseId: Long, serverUrl: String, authToken: String): NetworkResponse<Result> {
                submits += submission
                blockedSubmit?.await()
                return if (submitFailure) NetworkResponse.Failure(IOException("offline")) else NetworkResponse.Response(Result(submission = submission))
            }
        }
        private val participationService = object : ParticipationService {
            override val onArtemisContextChanged = flowOf(session)
            override suspend fun findParticipation(exerciseId: Long): NetworkResponse<Participation> {
                participationRequests++
                blockedParticipation?.await()
                return NetworkResponse.Response(participation)
            }
        }
        private val exerciseService = object : QuizExerciseService {
            override suspend fun findReviewAttempts(exerciseId: Long, serverUrl: String, authToken: String): NetworkResponse<List<QuizReviewAttempt>> = error("not reviewing attempts")
            override suspend fun findResultParticipation(
                exerciseId: Long, serverUrl: String, authToken: String, participationId: Long?, submissionId: Int?,
            ): NetworkResponse<Participation> = error("not reviewing results")
            override suspend fun findForStudent(exerciseId: Long, serverUrl: String, authToken: String) = NetworkResponse.Response(quiz)
            override suspend fun join(exerciseId: Long, password: String, serverUrl: String, authToken: String): NetworkResponse<QuizExercise.QuizBatch> = error("not joining")
        }
        private val server = object : ServerConfigurationService {
            override val serverUrl = flowOf(session.serverUrl)
            override suspend fun updateServerUrl(serverUrl: String) = Unit
        }
        private val account = object : AccountService {
            override val authenticationData = flowOf(AccountService.AuthenticationData.LoggedIn(session.authToken, session.loginName))
            override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = true
            override suspend fun logout() = Unit
        }
        private val network = object : NetworkStatusProvider {
            override val currentNetworkStatus = flowOf(NetworkStatusProvider.NetworkStatus.Internet)
        }
        private val time = object : ServerTimeService {
            override val onArtemisContextChanged = flowOf(session)
            override fun getServerClock() = getSynchronizedServerClock()
            override fun getSynchronizedServerClock() = isServerTimeKnown.filter { it }.map { serverClock }
        }
        private val serverClock = object : Clock {
            override fun now() = now + scope.testScheduler.currentTime.milliseconds
        }.offsetBy(Duration.ZERO)
        private val websocket = object : WebsocketProvider {
            override val connectionState = connection
            override val isConnected = flowOf(true)
            override fun <T : Any> subscribe(topic: String, deserializer: DeserializationStrategy<T>): Flow<WebsocketProvider.WebsocketData<T>> = emptyFlow()
            @Suppress("UNCHECKED_CAST")
            override fun <T : Any> subscribeMessage(topic: String, deserializer: DeserializationStrategy<T>): Flow<T> =
                if (topic == "/topic/courses/1/quizExercises") quizzesOfCourse as Flow<T> else emptyFlow()
            override suspend fun <T> convertAndSend(headers: StompSendHeaders, body: T, serializer: SerializationStrategy<T>): StompReceipt? = null
            override fun requestTryReconnect() = Unit
        }
        fun model(
            type: QuizType.WorkableQuizType = QuizType.Live,
            context: CoroutineContext = scope.backgroundScope.coroutineContext,
        ) = QuizParticipationViewModel(
            courseId = 1, exerciseId = quiz.id, quizType = type, savedStateHandle = SavedStateHandle(),
            quizExerciseService = exerciseService, serverConfigurationService = server, accountService = account,
            quizParticipationService = uploads, websocketProvider = websocket, networkStatusProvider = network,
            participationService = participationService, serverTimeService = time,
            coroutineContext = context,
        )
    }
}
