package de.tum.informatics.www1.artemis.native_app.feature.lectureview

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.transformLatest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.ReloadingContent
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.onSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.retryOnInternet
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.performAutoReloadingNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseExerciseService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ServerTimeService
import de.tum.informatics.www1.artemis.native_app.core.data.stateIn
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.authToken
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnit
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitExercise
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.BaseExerciseListViewModel
import de.tum.informatics.www1.artemis.native_app.core.ui.serverUrlStateFlow
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.service.LectureService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.ChannelService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.plus
import kotlin.time.Clock
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class LectureViewModel(
    private val lectureId: Long,
    private val networkStatusProvider: NetworkStatusProvider,
    private val lectureService: LectureService,
    private val serverConfigurationService: ServerConfigurationService,
    private val accountService: AccountService,
    private val liveParticipationService: LiveParticipationService,
    private val savedStateHandle: SavedStateHandle,
    private val channelService: ChannelService,
    serverTimeService: ServerTimeService,
    courseExerciseService: CourseExerciseService,
    private val coroutineContext: CoroutineContext = EmptyCoroutineContext
) : BaseExerciseListViewModel(courseExerciseService) {

    companion object {
        private const val LECTURE_UNIT_COMPLETED_MAP_TAG = "LECTURE_UNIT_COMPLETED_MAP_TAG"
    }

    private val lectureUnitCompletedMap: Flow<Map<Long, Boolean>> =
        savedStateHandle.getStateFlow(LECTURE_UNIT_COMPLETED_MAP_TAG, emptyMap())

    private val reloadingLecture = ReloadingContent<Lecture>()

    val isRefreshing: StateFlow<Boolean> = reloadingLecture.isRefreshing

    val refreshFailed: Flow<Unit> = reloadingLecture.refreshFailed

    private val completionRequests = Mutex()

    /**
     * What the server knows about the lecture units with changes that are not answered yet.
     */
    private val savedCompletion = mutableMapOf<Long, Boolean>()

    private val pendingCompletionChanges = mutableMapOf<Long, Int>()

    /**
     * The server renews the token of a login in use. That is no reason to load the lecture again, another login is.
     */
    private val loginName: Flow<String?> = accountService.authenticationData
        .map { (it as? AccountService.AuthenticationData.LoggedIn)?.username }
        .distinctUntilChanged()

    val lectureDataState: StateFlow<DataState<Lecture>> =
        combine(
            serverConfigurationService.serverUrl,
            loginName
        ) { serverUrl, _ -> serverUrl }
            .flatMapLatest { serverUrl ->
                reloadingLecture.load(requestReload) {
                    retryOnInternet(networkStatusProvider.currentNetworkStatus) {
                        // Not while a change of the completion is saved, because the answer could lack that change.
                        completionRequests.withLock {
                            lectureService.loadLecture(
                                lectureId, serverUrl, accountService.authToken.first()
                            )
                                .onSuccess { showLoadedCompletion(it) }
                        }
                    }
                }
            }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, DataState.Loading())

    val serverUrl: StateFlow<String> = serverUrlStateFlow(serverConfigurationService)

    /**
     * The lecture with updated participations as they arrive.
     */
    private val latestLectureDataState: StateFlow<DataState<Lecture>> =
        lectureDataState.transformLatest { lectureDataState ->
            when (lectureDataState) {
                is DataState.Success -> {
                    emit(lectureDataState)

                    val currentLectureUnits = lectureDataState.data.lectureUnits.toMutableList()

                    // Start listening for participation updates
                    merge(
                        liveParticipationService
                            .personalSubmissionUpdater
                            .mapFilterToNewParticipationData(),
                        startedExerciseFlow
                    ).collect { newParticipationData ->
                        // Find lecture unit that contains the exercise
                        val lectureUnitIndex = currentLectureUnits.indexOfFirst { lectureUnit ->
                            val exercise = (lectureUnit as? LectureUnitExercise)?.exercise
                            exercise != null && exercise.id == newParticipationData.exerciseId
                        }

                        // This quite definitely should never happen, because newParticipationData comes from a click on a lecture unit
                        if (lectureUnitIndex == -1) return@collect

                        val lectureUnit =
                            currentLectureUnits[lectureUnitIndex] as? LectureUnitExercise
                                ?: return@collect // Should not happen

                        val lectureUnitExercise = lectureUnit.exercise
                            ?: return@collect // Should not happen

                        val newLectureUnit = lectureUnit.copy(
                            exercise = lectureUnitExercise.withUpdatedParticipation(
                                newParticipationData.newParticipation
                            )
                        )

                        currentLectureUnits[lectureUnitIndex] = newLectureUnit
                        emit(DataState.Success(lectureDataState.data.copy(lectureUnits = currentLectureUnits)))
                    }
                }

                else -> emit(lectureDataState)
            }
        }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    private val serverClock: Flow<Clock> = serverTimeService.onArtemisContextChanged.flatMapLatest {
        serverTimeService.getServerClock()
    }
        .shareIn(viewModelScope + coroutineContext, SharingStarted.WhileSubscribed(1.seconds), replay = 1)

    /**
     * Only emits the lecture units that are already released.
     */
    private val visibleLectureUnits: Flow<List<LectureUnit>> =
        transformLatest(
            latestLectureDataState.filterSuccess(),
            serverClock
        ) { lecture, serverClock ->
            while (true) {
                val now = serverClock.now()

                // Find the release date that will happen next
                val nextRelease = lecture
                    .lectureUnits
                    .mapNotNull { it.releaseDate }
                    .filter { it > now }
                    .minOrNull()

                if (nextRelease != null) {
                    // Emit those which have already been released
                    emit(lecture.lectureUnits.filter {
                        val releaseDate = it.releaseDate
                        releaseDate == null || releaseDate < now
                    })

                    // Wait for the next release
                    val waitingTime = nextRelease - now
                    delay(waitingTime + 500.milliseconds)
                } else {
                    // Emit the current values and finish
                    emit(lecture.lectureUnits)
                    break
                }
            }
        }
            .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    val lectureUnitsLoaded: StateFlow<Boolean> = visibleLectureUnits.map { true }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    val lectureUnits: StateFlow<List<LectureUnit>> = combine(
        visibleLectureUnits,
        lectureUnitCompletedMap
    ) { visibleLectureUnits, lectureUnitCompletedMap ->
        visibleLectureUnits.map { lectureUnit ->
            val isCompleted = lectureUnitCompletedMap[lectureUnit.id] ?: lectureUnit.completed
            lectureUnit.withCompleted(isCompleted)
        }
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, emptyList())

    val channelDataState: StateFlow<DataState<ChannelChat>> = lectureDataState.flatMapLatest { lecture ->
            when (lecture) {
                is DataState.Success -> {
                    channelService.performAutoReloadingNetworkCall(networkStatusProvider) {
                        getLectureChannel(lectureId)
                    }
                }
                else -> flowOf(DataState.Loading())
            }
        }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, DataState.Loading())

    /**
     * Shows the change at once and takes it back if the server does not accept it.
     */
    fun updateLectureUnitIsComplete(
        lectureUnitId: Long,
        isCompleted: Boolean
    ): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            val pendingChanges = pendingCompletionChanges[lectureUnitId] ?: 0
            if (pendingChanges == 0) {
                savedCompletion[lectureUnitId] = lectureUnits.value.any { it.id == lectureUnitId && it.completed }
            }
            pendingCompletionChanges[lectureUnitId] = pendingChanges + 1
            showLectureUnitIsComplete(lectureUnitId, isCompleted)

            // One after the other, so that the last change of the user is also the last one on the server.
            val isSuccessful = completionRequests.withLock {
                lectureService.completeLectureUnit(
                    lectureUnitId = lectureUnitId,
                    lectureId = lectureId,
                    completed = isCompleted,
                    serverUrl = serverConfigurationService.serverUrl.first(),
                    authToken = accountService.authToken.first()
                )
                    .bind { true }
                    .or(false)
            }

            if (isSuccessful) savedCompletion[lectureUnitId] = isCompleted

            val remainingChanges = pendingCompletionChanges.getValue(lectureUnitId) - 1
            pendingCompletionChanges[lectureUnitId] = remainingChanges
            if (remainingChanges == 0) {
                showLectureUnitIsComplete(lectureUnitId, savedCompletion.getValue(lectureUnitId))
            }

            isSuccessful
        }
    }

    /**
     * Shows what the server knows, except for changes that are not answered yet.
     */
    private fun showLoadedCompletion(lecture: Lecture) {
        val loaded = lecture.lectureUnits.associate { it.id to it.completed }
        val pending = pendingCompletionChanges.filterValues { it > 0 }.keys
        val shown = savedStateHandle.get<Map<Long, Boolean>>(LECTURE_UNIT_COMPLETED_MAP_TAG).orEmpty()

        savedCompletion += loaded.filterKeys { it in pending }
        savedStateHandle[LECTURE_UNIT_COMPLETED_MAP_TAG] = loaded + shown.filterKeys { it in pending }
    }

    private fun showLectureUnitIsComplete(lectureUnitId: Long, isCompleted: Boolean) {
        val completedMap = savedStateHandle.get<Map<Long, Boolean>>(LECTURE_UNIT_COMPLETED_MAP_TAG).orEmpty()
        savedStateHandle[LECTURE_UNIT_COMPLETED_MAP_TAG] = completedMap + (lectureUnitId to isCompleted)
    }
}
