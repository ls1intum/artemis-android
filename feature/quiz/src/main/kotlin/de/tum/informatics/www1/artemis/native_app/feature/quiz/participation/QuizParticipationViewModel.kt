package de.tum.informatics.www1.artemis.native_app.feature.quiz.participation

import kotlin.time.Duration
import de.tum.informatics.www1.artemis.native_app.core.common.offsetBy
import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.ClockWithOffset
import de.tum.informatics.www1.artemis.native_app.core.common.hasPassedFlow
import de.tum.informatics.www1.artemis.native_app.core.common.withPrevious
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.onSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ParticipationService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ServerTimeService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.authToken
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.MultipleChoiceQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.QuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.ShortAnswerQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quizEnded
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.QuizSubmission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.quiz.DragAndDropSubmittedAnswer
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.quiz.MultipleChoiceSubmittedAnswer
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.quiz.ShortAnswerSubmittedAnswer
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.quiz.SubmittedAnswer
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.quiz.AnswerOptionId
import de.tum.informatics.www1.artemis.native_app.feature.quiz.BaseQuizViewModel
import de.tum.informatics.www1.artemis.native_app.feature.quiz.DragAndDropStorageData
import de.tum.informatics.www1.artemis.native_app.feature.quiz.DragItemId
import de.tum.informatics.www1.artemis.native_app.feature.quiz.DropLocationId
import de.tum.informatics.www1.artemis.native_app.feature.quiz.MultipleChoiceStorageData
import de.tum.informatics.www1.artemis.native_app.feature.quiz.QuizType
import de.tum.informatics.www1.artemis.native_app.feature.quiz.ShortAnswerStorageData
import de.tum.informatics.www1.artemis.native_app.feature.quiz.quizResult
import de.tum.informatics.www1.artemis.native_app.feature.quiz.quizSubmission
import de.tum.informatics.www1.artemis.native_app.feature.quiz.service.QuizExerciseService
import de.tum.informatics.www1.artemis.native_app.feature.quiz.service.QuizParticipationService
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.parcelize.Parcelize
import kotlin.Result
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.seconds
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result as SubmissionResult

/**
 * This class persists the answers/solutions of the user in the saved state handle.
 * This implementation does not make any assumptions about the uniqueness of ids across quiz questions.
 */
internal class QuizParticipationViewModel(
    courseId: Long,
    private val exerciseId: Long,
    val quizType: QuizType.WorkableQuizType,
    private val savedStateHandle: SavedStateHandle,
    private val quizExerciseService: QuizExerciseService,
    private val serverConfigurationService: ServerConfigurationService,
    private val accountService: AccountService,
    private val quizParticipationService: QuizParticipationService,
    private val websocketProvider: WebsocketProvider,
    networkStatusProvider: NetworkStatusProvider,
    participationService: ParticipationService,
    serverTimeService: ServerTimeService,
    private val coroutineContext: CoroutineContext = EmptyCoroutineContext
) : BaseQuizViewModel<QuizParticipationViewModel.DirectShortAnswerStorageData, QuizParticipationViewModel.DirectDragAndDropStorageData, QuizParticipationViewModel.DirectMultipleChoiceStorageData>(
    exerciseId,
    quizType,
    quizExerciseService,
    networkStatusProvider,
    serverConfigurationService,
    accountService,
    participationService,
    coroutineContext
) {

    private companion object {
        private const val TAG_SHORT_ANSWER_DATA = "short_answer_data"
        private const val TAG_DRAG_AND_DROP_DATA = "drag_and_drop_data"
        private const val TAG_MULTIPLE_CHOICE_DATA = "multiple_choice_data"

        /**
         * How often the answers of a live quiz are saved at most while they change, the same interval as in the web app and the iOS app
         */
        private val AUTOSAVE_INTERVAL = 30.seconds

        /**
         * How long before the end of a live quiz every change is saved right away
         */
        private val SAVE_IMMEDIATELY_BEFORE_END = 10.seconds

        /**
         * How long to wait until the server knows a subscription, as it does not confirm it
         */
        private val SUBSCRIPTION_SETTLE_TIME = 5.seconds
    }

    private val quizExerciseChannel = "/topic/courses/$courseId/quizExercises"


    /**
     * Use server time for best time approximation.
     * The server time may change multiple times, as new clocks may be emitted regularly
     */
    private val synchronizedServerClock: Flow<ClockWithOffset?> = serverTimeService.onArtemisContextChanged.flatMapLatest {
        serverTimeService.getSynchronizedServerClock()
    }
        .onStart<ClockWithOffset?> { emit(null) }
        .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    private val serverClock: Flow<ClockWithOffset> = synchronizedServerClock
        .map { it ?: Clock.System.offsetBy(Duration.ZERO) }

    /**
     * The clock the working time of the quiz is measured with. The server decides when a live quiz ends. The working time
     * of a practice quiz starts on this device, so a synchronisation with the server must not change it.
     *
     * Null as long as the server time is unknown. The clock of the device may be wrong, so it must not end a live quiz.
     */
    val quizClock: Flow<Clock?> = when (quizType) {
        QuizType.Live -> synchronizedServerClock
        QuizType.Practice -> flowOf(Clock.System)
    }

    private val participationUpdater: Flow<Participation> = when (quizType) {
        QuizType.Live -> {
            websocketProvider.subscribeMessage(
                "/user/topic/exercise/$exerciseId/participation",
                Participation.serializer()
            )
                .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)
        }

        QuizType.Practice -> emptyFlow()
    }

    private val exerciseUpdater: Flow<QuizExercise> = when (quizType) {
        QuizType.Live -> {
            websocketProvider.subscribeMessage(
                quizExerciseChannel,
                QuizExercise.serializer()
            )
                // The channel announces every quiz of the course
                .filter { it.id == exerciseId }
        }

        QuizType.Practice -> emptyFlow()
    }

    val isConnected: Flow<Boolean> = websocketProvider.isConnected
        .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    private val latestParticipation: Flow<Participation> = participationUpdater
        .onStart { emit(initialParticipation.first()) }
        .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    private val initialSubmission: Flow<QuizSubmission> = latestParticipation
        .map { latestParticipation -> latestParticipation.quizSubmission ?: QuizSubmission() }

    /**
     * The answers of the submission that is on its way or that the server has accepted. They replace the draft, so
     * that the student always sees what was submitted.
     */
    private val submittedAnswers: MutableStateFlow<Answers?> = MutableStateFlow(null)

    /**
     * Map the question id to the data
     */
    override val shortAnswerData: Flow<Map<Long, DirectShortAnswerStorageData>> =
        draftOrSubmitted(TAG_SHORT_ANSWER_DATA) { it.shortAnswer }

    override val dragAndDropData: Flow<Map<Long, DirectDragAndDropStorageData>> =
        draftOrSubmitted(TAG_DRAG_AND_DROP_DATA) { it.dragAndDrop }

    override val multipleChoiceData: Flow<Map<Long, DirectMultipleChoiceStorageData>> =
        draftOrSubmitted(TAG_MULTIPLE_CHOICE_DATA) { it.multipleChoice }

    private val answeredQuestionCount: Flow<Int> = combine(
        quizQuestionsRandomOrder,
        shortAnswerData,
        dragAndDropData,
        multipleChoiceData,
        ::computeAnsweredQuestionCount
    )

    val haveAllQuestionsBeenAnswered: Flow<Boolean> =
        combine(
            answeredQuestionCount,
            quizQuestionsRandomOrder
        ) { answeredQuestionCount, quizQuestions ->
            answeredQuestionCount == quizQuestions.size
        }

    /**
     * Emitted to when the user clicks on start batch/join batch
     */
    private val joinBatchFlow = MutableSharedFlow<QuizExercise.QuizBatch>()

    private val batchUpdater: Flow<QuizExercise> = when (quizType) {
        QuizType.Live -> {
            val quizExerciseDataStateBatch: Flow<QuizExercise.QuizBatch> = quizExerciseDataState
                .filterSuccess()
                .mapNotNull { it.quizBatches.orEmpty().firstOrNull() }

            merge(
                quizExerciseDataStateBatch,
                joinBatchFlow
            )
                .flatMapLatest { batch ->
                    if (batch.started != true && batch.id != null) {
                        websocketProvider.subscribeMessage(
                            "$quizExerciseChannel/${batch.id ?: 0}",
                            QuizExercise.serializer()
                        )
                    } else emptyFlow()
                }
        }

        QuizType.Practice -> emptyFlow()
    }
        .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    /**
     * Everything depends on this quiz exercise
     */
    private val quizExercise: Flow<QuizExercise> = merge(
        quizExerciseDataState.filterSuccess(),
        exerciseUpdater,
        batchUpdater
    )
        .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    val overallPoints: Flow<Double> = quizExercise.map { exercise ->
        exercise.quizQuestions.sumOf { it.points ?: 0.0 }
    }
        .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    val quizBatch: Flow<QuizExercise.QuizBatch?> = merge(
        quizExercise.map { it.quizBatches.orEmpty().firstOrNull() },
        joinBatchFlow
    )
        .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    /**
     * The start date of the quiz in server time.
     */
    private val startDate: Flow<Instant> = when (quizType) {
        QuizType.Live -> {
            // The start date depends on the quiz batches
            quizBatch.transformLatest { quizBatch ->
                val batchStartTime = quizBatch?.startTime
                if (batchStartTime != null) {
                    emit(batchStartTime)
                } else {
                    val systemTimeStart = Clock.System.now()
                    // The start time always stays the same. But the offset might change
                    emitAll(
                        serverClock.map { clock ->
                            systemTimeStart + clock.delta
                        }
                    )
                }
            }
        }

        QuizType.Practice -> {
            // For practice quizzed, the working time simply starts when the quiz is loaded
            quizExercise.map { Clock.System.now() }
        }
    }
        .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    val endDate: Flow<Instant> = combine(startDate, quizExercise) { startDate, quizExercise ->
        startDate + (quizExercise.duration ?: 0).seconds
    }

    private val endDateHasPassed: Flow<Boolean> =
        combine(endDate, quizClock) { endDate, clock -> clock?.let { endDate.hasPassedFlow(it) } ?: flowOf(false) }
            .flatMapLatest { it }

    /**
     * Whether the due date of the quiz, which the server sets when the quiz ends, has passed
     */
    private val dueDateHasPassed: Flow<Boolean> =
        combine(quizExercise, quizClock) { exercise, clock -> clock?.let { exercise.quizEnded(it) } ?: flowOf(false) }
            .flatMapLatest { it }

    val waitingForQuizStart: Flow<Boolean> = when (quizType) {
        QuizType.Live -> {
            combine(
                dueDateHasPassed,
                quizBatch
            ) { quizEnded, batch ->
                if (quizEnded) {
                    false
                } else batch == null || batch.started == false
            }
        }
        // In practice quizzes there is no waiting period.
        QuizType.Practice -> flowOf(false)
    }

    /**
     * Set to true after the initial submission was loaded and the values have been stored
     */
    private val hasStoredInitialSubmission = MutableStateFlow(false)

    private data class Answers(
        val dragAndDrop: Map<Long, DirectDragAndDropStorageData>,
        val multipleChoice: Map<Long, DirectMultipleChoiceStorageData>,
        val shortAnswer: Map<Long, DirectShortAnswerStorageData>,
    )

    private var restoredAnswers: Answers? = null

    /**
     * The answers as the server has them, null if unknown, e.g. while they are saved or after saving them failed
     */
    private var savedAnswers: Answers? = null

    override val questionDataReady: Flow<Boolean>
        get() = if (quizType is QuizType.Live) hasStoredInitialSubmission else flowOf(true)

    /**
     * Set when the user has uploaded a submission using the submit button
     */
    private val uploadedSubmission: MutableStateFlow<QuizSubmission?> = MutableStateFlow(null)

    private var submission: Deferred<Boolean>? = null

    private val _submissionProgress = MutableStateFlow(SubmissionProgress.Idle)

    /**
     * Kept here and not in the UI, because the upload continues when the UI is created again, e.g. after a rotation
     */
    val submissionProgress: StateFlow<SubmissionProgress> = _submissionProgress

    /**
     * A change that is made while the answers are submitted would neither be part of the submission nor be saved
     */
    private val canEdit: Boolean
        get() = _submissionProgress.value != SubmissionProgress.Submitting && uploadedSubmission.value == null

    /**
     * The uploads of the answers of a live quiz go out one after the other. Artemis creates the answers twice when
     * a save and the submit reach it at the same time, and then scores whichever it finds: with the old answer of an
     * autosave that is still on its way when the student submits, a student lost the points of their last answer.
     */
    private val uploadMutex = Mutex()

    /**
     * Emitted to when the user asks to save the current answers again, e.g. after saving them failed
     */
    private val onRequestSaveSubmission = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * The outcome of the latest save of the answers of a live quiz. Like the web app and the iOS app, the answers are saved through the REST API, at most every
     * [AUTOSAVE_INTERVAL] while they change, and right away shortly before the quiz ends.
     */
    val latestSavedSubmission: Flow<Result<QuizSubmission>> = flow {
        // The answers of a practice quiz are only sent when the practice is submitted
        if (quizType !is QuizType.Live) return@flow

        // Wait for the initial storage to avoid uploading an empty submission
        hasStoredInitialSubmission.filter { it }.first()
        val baseline = checkNotNull(restoredAnswers)

        val changedAnswers = combine(
            dragAndDropData,
            multipleChoiceData,
            shortAnswerData
        ) { dragAndDropData, multipleChoiceData, shortAnswerData ->
            Answers(dragAndDropData, multipleChoiceData, shortAnswerData)
        }
            // The first collected value may already contain an edit. Ignore only the untouched restored baseline.
            .dropWhile { it == baseline }
            .conflate()
            .transform { answers ->
                emit(answers)
                // Changes made in the meantime are saved together when the interval has passed. Shortly before the end, nothing is held back.
                val timeUntilEnd = endDate.first() - serverClock.first().now()
                delay(minOf(AUTOSAVE_INTERVAL, timeUntilEnd - SAVE_IMMEDIATELY_BEFORE_END))
            }

        // A save the user asks for does not wait for the interval
        val requestedAnswers = onRequestSaveSubmission.map {
            Answers(dragAndDropData.first(), multipleChoiceData.first(), shortAnswerData.first())
        }

        emitAll(
            merge(changedAnswers, requestedAnswers)
                // Submitted answers cannot be changed anymore
                .filter { uploadedSubmission.value == null }
                .mapNotNull { saveSubmission() }
        )
    }
        .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    val latestSubmission: StateFlow<QuizSubmission> = flow {
        when (quizType) {
            QuizType.Live -> {
                // For live quizzes, the latest submission is the one from the latest participation
                emitAll(
                    merge(
                        initialSubmission,
                        latestSavedSubmission.mapNotNull { it.getOrNull() },
                        uploadedSubmission.filterNotNull()
                    )
                )
            }

            QuizType.Practice -> emitAll(uploadedSubmission.filterNotNull())
        }
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, QuizSubmission())

    /**
     * Whether the student has submitted the quiz. Otherwise, a quiz that has ended is over because of the time.
     */
    val hasSubmitted: Flow<Boolean> =
        when (quizType) {
            QuizType.Live -> combine(
                latestParticipation,
                latestSubmission
            ) { latestParticipation, latestSubmission ->
                latestParticipation.initializationState == Participation.InitializationState.FINISHED
                        || latestSubmission.submitted == true
            }

            QuizType.Practice -> uploadedSubmission.map { it != null }
        }

    val quizEndedStatus: Flow<Boolean> =
        when (quizType) {
            QuizType.Live -> combine(
                dueDateHasPassed,
                quizBatch,
                endDateHasPassed,
                hasSubmitted
            ) { quizEnded, batch, endDateHasPassed, hasSubmitted ->
                ((quizEnded) || (batch != null && batch.ended == true))
                        || endDateHasPassed
                        || hasSubmitted
            }

            QuizType.Practice ->
                merge(
                    hasSubmitted,
                    endDateHasPassed
                )
        }

    private val resultFromSubmission = MutableSharedFlow<SubmissionResult>()
    val result: StateFlow<SubmissionResult?> =
        merge(
            latestParticipation.map { it.quizResult },
            resultFromSubmission
        )
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch(coroutineContext) {
            combine(waitingForQuizStart, quizBatch) { a, b -> a to b }
                .collectLatest { (isWaitingForQuizStart, batch) ->
                    val startTime = batch?.startTime
                    if (isWaitingForQuizStart && startTime != null) {
                        // Wait until the start time has begun. The delay may be restarted multiple times when the server clock changes.
                        serverClock.mapLatest { serverClock ->
                            delay(startTime - serverClock.now() + 1.seconds)
                        }.first()

                        reloadUntilQuizQuestionsAreLoaded()
                    }
                }
        }

        // For batched quizzes, the logic simply swaps from waiting to not waiting
        // Therefore, in these cases we need to trigger a reload
        viewModelScope.launch(coroutineContext) {
            waitingForQuizStart.withPrevious().collectLatest { (previouslyWaiting, nowWaiting) ->
                if (previouslyWaiting == true && !nowWaiting) {

                    reloadUntilQuizQuestionsAreLoaded()
                }
            }
        }

        // Handle disconnects in quiz waiting screen
        viewModelScope.launch(coroutineContext) {
            // The quiz may have been loaded before the connection was established, so the first connection counts as a new one
            var wasConnected = false

            combine(
                waitingForQuizStart,
                websocketProvider.connectionState
            ) { a, b -> a to b }
                .distinctUntilChanged()
                .collect { (isWaitingForQuizStart, connectionStatus) ->
                    val isDisconnected = connectionStatus is WebsocketProvider.WebsocketConnectionState.WithSession
                            && !connectionStatus.isConnected

                    if (isWaitingForQuizStart && (isDisconnected || (connectionStatus.isConnected && !wasConnected))) {
                        // We may have missed the exercise start, trigger reload now. Reload again when the connection
                        // is established, as the start may have been announced in the meantime.
                        requestReload.tryEmit(Unit)
                    }

                    wasConnected = connectionStatus.isConnected
                }
        }

        // The server neither confirms a subscription nor repeats a start that it announced before it knew the subscription.
        // Therefore, load the quiz once more when the subscription should be active.
        viewModelScope.launch(coroutineContext) {
            combine(
                waitingForQuizStart,
                websocketProvider.connectionState,
                quizExercise,
                quizBatch
            ) { isWaitingForQuizStart, connectionStatus, exercise, batch ->
                val isStartAnnounced = batch != null || exercise.quizMode == QuizExercise.QuizMode.SYNCHRONIZED
                if (isWaitingForQuizStart && connectionStatus.isConnected && isStartAnnounced) batch?.id ?: 0 else null
            }
                .distinctUntilChanged()
                .collectLatest { awaitedBatch ->
                    if (awaitedBatch != null) {
                        delay(SUBSCRIPTION_SETTLE_TIME)
                        requestReload.tryEmit(Unit)
                    }
                }
        }

        viewModelScope.launch(coroutineContext) {
            // First wait for the initial submission to load. Then fill the savedStateHandle with it
            val initialSubmission = initialSubmission.first()
            fillSavedStateHandleFromSubmission(initialSubmission)
            restoredAnswers = Answers(dragAndDropData.first(), multipleChoiceData.first(), shortAnswerData.first())
            savedAnswers = restoredAnswers

            hasStoredInitialSubmission.value = true
        }

        if (quizType is QuizType.Practice) {
            viewModelScope.launch(coroutineContext) {
                // Wait for the quiz to end
                quizEndedStatus.first { it }

                // Submit to display results. The ui handles displaying the results automatically
                submit().await()
            }
        }
    }

    private suspend fun reloadUntilQuizQuestionsAreLoaded() {
        while (true) {
            requestReload.tryEmit(Unit)
            delay(1.seconds)

            val questions = quizQuestionsRandomOrder.first()
            val hasEnded = quizEndedStatus.first()
            if (questions.isNotEmpty() || hasEnded) return
        }
    }

    /**
     * @return the submission that is already on its way, if there is one
     */
    fun submit(): Deferred<Boolean> {
        submission?.let { return it }

        _submissionProgress.value = SubmissionProgress.Submitting

        // Waits for a save that is on its way, and builds the submission after it, from the answers as they are then
        val newSubmission = viewModelScope.async(coroutineContext) { uploadMutex.withLock { submitImpl() } }
        submission = newSubmission
        newSubmission.invokeOnCompletion { cause ->
            // Otherwise, the submission was cancelled, and there may already be a new one
            if (submission === newSubmission) {
                onSubmissionDone(
                    if (cause == null && !newSubmission.getCompleted()) SubmissionProgress.Failed else SubmissionProgress.Idle
                )
            }
        }

        return newSubmission
    }

    fun cancelSubmission() {
        submission?.cancel()
        onSubmissionDone(SubmissionProgress.Idle)
    }

    fun onSubmissionFailureShown() {
        if (_submissionProgress.value == SubmissionProgress.Failed) _submissionProgress.value = SubmissionProgress.Idle
    }

    private fun onSubmissionDone(progress: SubmissionProgress) {
        submission = null
        if (uploadedSubmission.value == null) submittedAnswers.value = null
        _submissionProgress.value = progress
    }

    private suspend fun submitImpl(): Boolean {
        // The practice completion watcher and the user can both request the same final submission.
        if (uploadedSubmission.value != null) return true
        // Submit can be available before the independently scheduled answer restoration completes.
        if (quizType is QuizType.Live) hasStoredInitialSubmission.first { it }

        val answers = Answers(dragAndDropData.first(), multipleChoiceData.first(), shortAnswerData.first())
        submittedAnswers.value = answers

        val submission = buildSubmission(
            questions = quizQuestionsRandomOrder.first(),
            isFinalSubmission = true,
            shortAnswerData = answers.shortAnswer,
            dragAndDropData = answers.dragAndDrop,
            multipleChoiceData = answers.multipleChoice,
            serverClock = serverClock.first()
        )

        val serverUrl = serverConfigurationService.serverUrl.first()
        val authToken = accountService.authToken.first()

        return when (quizType) {
            QuizType.Live -> quizParticipationService.submitForLiveMode(
                submission, exerciseId, serverUrl, authToken
            )

            QuizType.Practice -> {
                val resultResponse = quizParticipationService.submitForPractice(
                    submission, exerciseId, serverUrl, authToken
                )

                if (resultResponse is NetworkResponse.Response) {
                    resultFromSubmission.emit(resultResponse.data)
                }

                resultResponse
            }
        }
            .onSuccess {
                uploadedSubmission.value = submission
            }
            .bind { true }
            .or(false)
    }

    /**
     * Request to save the current answers right away
     */
    fun requestSaveSubmission() {
        onRequestSaveSubmission.tryEmit(Unit)
    }

    /**
     * Saves the answers of a live quiz that the autosave has not saved yet, to be called before the quiz is left.
     *
     * @return whether the server has all answers now
     */
    fun saveUnsavedAnswers(): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            // Before the answers are restored, the student cannot have changed anything
            if (quizType !is QuizType.Live || !hasStoredInitialSubmission.value) return@async true

            saveSubmission(onlyIfUnsaved = true)?.isSuccess ?: true
        }
    }

    /**
     * Always saves the latest answers, so that a save which had to wait for another one does not restore older answers.
     *
     * @return the outcome of the save, or null if there was nothing left to save: the quiz was submitted while
     * this save was waiting for the upload of the submit to be done
     */
    private suspend fun saveSubmission(onlyIfUnsaved: Boolean = false): Result<QuizSubmission>? = uploadMutex.withLock {
        if (uploadedSubmission.value != null) return@withLock null

        val answers = Answers(dragAndDropData.first(), multipleChoiceData.first(), shortAnswerData.first())
        if (onlyIfUnsaved && answers == savedAnswers) return@withLock null

        val submission = buildSubmission(
            questions = quizQuestionsRandomOrder.first(),
            isFinalSubmission = false,
            dragAndDropData = answers.dragAndDrop,
            multipleChoiceData = answers.multipleChoice,
            shortAnswerData = answers.shortAnswer,
            serverClock = serverClock.first()
        )

        // If the request fails, the server may still have received the answers
        savedAnswers = null

        quizParticipationService.saveForLiveMode(
            submission,
            exerciseId,
            serverConfigurationService.serverUrl.first(),
            accountService.authToken.first()
        )
            .onSuccess { savedAnswers = answers }
            .bind { Result.success(submission) }
            .or(Result.failure(RuntimeException("Could not save the answers")))
    }

    /**
     * Load the saved state handle with the values from the given submission
     */
    private fun fillSavedStateHandleFromSubmission(submission: QuizSubmission) {
        val dragAndDropData: MutableMap<Long, DragAndDropStorageData> = mutableMapOf()
        val shortAnswerData: MutableMap<Long, ShortAnswerStorageData> = mutableMapOf()
        val multipleChoiceData: MutableMap<Long, MultipleChoiceStorageData> = mutableMapOf()

        submission.submittedAnswers.forEach { submittedAnswer ->
            val quizQuestionId = submittedAnswer.quizQuestion?.id ?: 0

            when (submittedAnswer) {
                is DragAndDropSubmittedAnswer -> {
                    dragAndDropData[quizQuestionId] = DirectDragAndDropStorageData(
                        submittedAnswer
                            .mappings
                            .associate {
                                val dragItemId = it.dragItem?.id ?: 0
                                val dropLocationId = it.dropLocation?.id ?: 0
                                dropLocationId to dragItemId
                            }
                    )
                }

                is MultipleChoiceSubmittedAnswer -> {
                    multipleChoiceData[quizQuestionId] =
                        DirectMultipleChoiceStorageData(
                            submittedAnswer
                                .selectedOptions
                                .associate {
                                    it.id to true
                                }
                        )
                }

                is ShortAnswerSubmittedAnswer -> {
                    shortAnswerData[quizQuestionId] =
                        DirectShortAnswerStorageData(
                            submittedAnswer
                                .submittedTexts
                                .associate {
                                    val spotId = it.spot?.spotNr ?: 0
                                    spotId to it.text.orEmpty()
                                }
                        )
                }
            }
        }

        savedStateHandle[TAG_DRAG_AND_DROP_DATA] = dragAndDropData
        savedStateHandle[TAG_SHORT_ANSWER_DATA] = shortAnswerData
        savedStateHandle[TAG_MULTIPLE_CHOICE_DATA] = multipleChoiceData
    }

    /**
     * Constructs a submission from the stored data in the savedStateHandle.
     */
    private fun buildSubmission(
        questions: List<QuizQuestion>,
        isFinalSubmission: Boolean,
        shortAnswerData: Map<Long, ShortAnswerStorageData>,
        dragAndDropData: Map<Long, DragAndDropStorageData>,
        multipleChoiceData: Map<Long, MultipleChoiceStorageData>,
        serverClock: Clock
    ): QuizSubmission {
        val submittedAnswers: List<SubmittedAnswer> = questions.map { question ->
            when (question) {
                is DragAndDropQuizQuestion -> {
                    val data = dragAndDropData[question.id]?.value.orEmpty()
                    val mappedMappingEntries = data
                        .map { (dropLocationId, dragItemId) ->
                            val dropLocation = DragAndDropQuizQuestion.DropLocation(
                                id = dropLocationId
                            )
                            val dragItem = DragAndDropQuizQuestion.DragItem(id = dragItemId)

                            DragAndDropSubmittedAnswer.DragAndDropMapping(
                                dropLocation = dropLocation,
                                dragItem = dragItem
                            )
                        }

                    DragAndDropSubmittedAnswer(
                        mappings = mappedMappingEntries,
                        quizQuestion = question
                    )
                }

                is MultipleChoiceQuizQuestion -> {
                    val data = multipleChoiceData[question.id]?.value.orEmpty()
                    val selectedOptions = question.answerOptions.filter { answerOption ->
                        data[answerOption.id] ?: false
                    }

                    MultipleChoiceSubmittedAnswer(
                        selectedOptions = selectedOptions,
                        quizQuestion = question
                    )
                }

                is ShortAnswerQuizQuestion -> {
                    val data = shortAnswerData[question.id]?.value.orEmpty()
                    val submittedTexts: List<ShortAnswerSubmittedAnswer.ShortAnswerSubmittedText> =
                        data.map { (spotNr, text) ->
                            val id = question
                                .spots
                                .firstOrNull { it.spotNr == spotNr }
                                ?.id ?: 0L

                            ShortAnswerSubmittedAnswer.ShortAnswerSubmittedText(
                                text = text,
                                spot = ShortAnswerQuizQuestion.ShortAnswerSpot(
                                    id = id,
                                    spotNr = spotNr
                                )
                            )
                        }

                    ShortAnswerSubmittedAnswer(
                        quizQuestion = question,
                        submittedTexts = submittedTexts
                    )
                }
            }
        }

        return QuizSubmission(
            submissionDate = serverClock.now(),
            submitted = isFinalSubmission,
            submittedAnswers = submittedAnswers,
            results = emptyList()
        )
    }

    private fun <T> draftOrSubmitted(tag: String, submitted: (Answers) -> Map<Long, T>): Flow<Map<Long, T>> =
        combine(savedStateHandle.getStateFlow(tag, emptyMap<Long, T>()), submittedAnswers) { draft, answers ->
            answers?.let(submitted) ?: draft
        }
            // Submitting and failing to do so do not change the answers, so they must not trigger another save
            .distinctUntilChanged()

    fun reconnectWebsocket() {
        viewModelScope.launch(coroutineContext) {
            websocketProvider.requestTryReconnect()
        }
    }

    fun joinBatch(passcode: String): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            val serverUrl = serverConfigurationService.serverUrl.first()
            val authToken = accountService.authToken.first()

            quizExerciseService.join(
                exerciseId = exerciseId,
                password = passcode,
                serverUrl = serverUrl,
                authToken = authToken
            )
                .onSuccess { quizBatch ->
                    joinBatchFlow.emit(quizBatch)

                    if (quizBatch.started == true) {
                        requestReload.emit(Unit)
                    }
                }
                .bind { true }
                .or(false)
        }
    }

    fun startBatch(): Deferred<Boolean> {
        return joinBatch("")
    }

    override fun constructDragAndDropData(
        questionId: Long,
        question: DragAndDropQuizQuestion,
        storageData: DirectDragAndDropStorageData?,
        availableDragItems: List<DragAndDropQuizQuestion.DragItem>,
        dropLocationMapping: Map<DragAndDropQuizQuestion.DropLocation, DragAndDropQuizQuestion.DragItem>
    ): QuizQuestionData.DragAndDropData {
        return QuizQuestionData.DragAndDropData.Editable(
            question = question,
            availableDragItems = availableDragItems,
            dropLocationMapping = dropLocationMapping,
            onDragItemIntoDropLocation = { itemId, dropId ->
                updateDragAndDropDropLocation(
                    questionId = questionId,
                    action = DragAndDropAction.Put(dropId, itemId)
                )
            },
            onClearDropLocation = { dropId ->
                updateDragAndDropDropLocation(
                    questionId = questionId,
                    action = DragAndDropAction.Clear(dropId)
                )
            },
            onSwapDropLocations = { oldDropLocationId, newDropLocationId ->
                updateDragAndDropDropLocation(
                    questionId = questionId,
                    action = DragAndDropAction.Swap(
                        oldDropLocationId,
                        newDropLocationId
                    )
                )
            }
        )
    }

    override fun constructMultipleChoiceData(
        questionId: Long,
        question: MultipleChoiceQuizQuestion,
        storageData: DirectMultipleChoiceStorageData?,
        multipleChoiceData: Map<Long, DirectMultipleChoiceStorageData>,
        optionSelectionMapping: Map<AnswerOptionId, Boolean>
    ): QuizQuestionData.MultipleChoiceData {
        return QuizQuestionData.MultipleChoiceData.Editable(
            question = question,
            optionSelectionMapping = optionSelectionMapping,
            onRequestChangeAnswerOptionSelectionState = change@{ optionId, isSelected ->
                if (!canEdit) return@change

                // if the mode is single choice, only one option can be selected at a time
                val newOptionSelectionMapping =
                    if (question.singleChoice) mutableMapOf()
                    else optionSelectionMapping.toMutableMap()

                newOptionSelectionMapping[optionId] = isSelected

                val newMultipleChoiceData = multipleChoiceData.toMutableMap()
                newMultipleChoiceData[questionId] =
                    DirectMultipleChoiceStorageData(newOptionSelectionMapping)

                savedStateHandle[TAG_MULTIPLE_CHOICE_DATA] = newMultipleChoiceData
            }
        )
    }

    override fun constructShortAnswerData(
        questionId: Long,
        question: ShortAnswerQuizQuestion,
        storageData: DirectShortAnswerStorageData?,
        shortAnswerData: Map<Long, DirectShortAnswerStorageData>,
        solutionTexts: Map<Int, String>
    ): QuizQuestionData.ShortAnswerData {
        return QuizQuestionData.ShortAnswerData.Editable(
            question = question,
            solutionTexts = solutionTexts,
            onUpdateSolutionText = update@{ spotId, newSolutionText ->
                if (!canEdit) return@update

                val newSolutionTexts = solutionTexts.toMutableMap()
                newSolutionTexts[spotId] = newSolutionText

                val newShortAnswerStorageData = shortAnswerData.toMutableMap()
                newShortAnswerStorageData[questionId] =
                    DirectShortAnswerStorageData(newSolutionTexts)

                savedStateHandle[TAG_SHORT_ANSWER_DATA] = newShortAnswerStorageData
            }
        )
    }

    /**
     * Updates the drag and drop storage in the saved state handle.
     */
    private fun updateDragAndDropDropLocation(
        questionId: Long,
        action: DragAndDropAction
    ) {
        if (!canEdit) return

        val dragAndDropAnswerData: Map<Long, DragAndDropStorageData> =
            savedStateHandle.get<Map<Long, DragAndDropStorageData>>(TAG_DRAG_AND_DROP_DATA)
                .orEmpty()
        val storageData = dragAndDropAnswerData[questionId]?.value.orEmpty()

        val newStorageData = storageData.toMutableMap()

        when (action) {
            is DragAndDropAction.Put -> {
                // One update, the state in between would be saved automatically without the item.
                newStorageData.values.removeAll { itemId -> itemId == action.dragItemId }
                newStorageData[action.dropLocationId] = action.dragItemId
            }

            is DragAndDropAction.Clear -> {
                newStorageData.remove(action.dropLocationId)
            }

            is DragAndDropAction.Swap -> {
                // there must be an item in previous.
                val inPrevious = newStorageData[action.previousDropLocationId] ?: return

                val inNew = newStorageData[action.newDropLocationId]
                if (inNew != null) {
                    newStorageData[action.previousDropLocationId] = inNew
                } else {
                    newStorageData.remove(action.previousDropLocationId)
                }

                newStorageData[action.newDropLocationId] = inPrevious
            }
        }

        val newAnswerData = dragAndDropAnswerData.toMutableMap()
        newAnswerData[questionId] = DirectDragAndDropStorageData(newStorageData)

        savedStateHandle[TAG_DRAG_AND_DROP_DATA] = newAnswerData
    }

    /**
     * Counts the questions with an answer, by the same rule as [QuizQuestionData.hasAnswer].
     */
    private fun computeAnsweredQuestionCount(
        questions: List<QuizQuestion>,
        shortAnswerData: Map<Long, ShortAnswerStorageData>,
        dragAndDropAnswerData: Map<Long, DragAndDropStorageData>,
        multipleChoiceData: Map<Long, MultipleChoiceStorageData>
    ): Int {
        return questions.count { question ->
            when (question) {
                is DragAndDropQuizQuestion -> dragAndDropAnswerData[question.id]
                    ?.value
                    .orEmpty()
                    .isNotEmpty()

                is MultipleChoiceQuizQuestion -> multipleChoiceData[question.id]
                    ?.value
                    .orEmpty()
                    .values
                    .any { isSelected -> isSelected }

                is ShortAnswerQuizQuestion -> shortAnswerData[question.id]
                    ?.value
                    .orEmpty()
                    .values
                    .any { text -> text.isNotBlank() }
            }
        }
    }

    enum class SubmissionProgress {
        Idle,
        Submitting,
        Failed
    }

    private sealed interface DragAndDropAction {
        /**
         * Place the item on a drop location, and remove it from the one it was on before.
         */
        data class Put(val dropLocationId: DropLocationId, val dragItemId: DragItemId) :
            DragAndDropAction

        /**
         * Move from one drop location to another, swapping the contents.
         * If one location does not hold a drag item, the null value is swapped.
         */
        data class Swap(
            val previousDropLocationId: DropLocationId,
            val newDropLocationId: DropLocationId
        ) : DragAndDropAction

        /**
         * Clear the drop location, returning the present drag item to the available items.
         */
        data class Clear(
            val dropLocationId: DropLocationId
        ) : DragAndDropAction
    }

    @Parcelize
    @JvmInline
    value class DirectDragAndDropStorageData(override val value: Map<DropLocationId, DragItemId>) :
        DragAndDropStorageData, Parcelable

    @Parcelize
    @JvmInline
    value class DirectMultipleChoiceStorageData(override val value: Map<AnswerOptionId, Boolean>) :
        MultipleChoiceStorageData, Parcelable

    @Parcelize
    @JvmInline
    value class DirectShortAnswerStorageData(override val value: Map<Int, String>) :
        ShortAnswerStorageData, Parcelable
}
