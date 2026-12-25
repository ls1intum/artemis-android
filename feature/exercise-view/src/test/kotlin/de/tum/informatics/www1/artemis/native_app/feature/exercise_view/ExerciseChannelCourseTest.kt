package de.tum.informatics.www1.artemis.native_app.feature.exercise_view

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseExerciseService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ExerciseService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.ExerciseViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.ChannelService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.impl.ChannelServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseChannelCourseTest {

    @Test
    fun `the channel is requested in the course of the exercise`() {
        val previousCourse = ArtemisContextImpl.Course("https://artemis.example", "token", "student", 1)
        val requestedCourses = mutableListOf<Long>()
        val channelService = object : ChannelService by ChannelServiceStub {
            override val onArtemisContextChanged: Flow<ArtemisContext.Course> = flowOf(previousCourse)

            override suspend fun getExerciseChannel(
                courseId: Long,
                exerciseId: Long
            ): NetworkResponse<ChannelChat> {
                requestedCourses += courseId
                return NetworkResponse.Response(ChannelChat(id = 9, name = "exercise-channel"))
            }
        }
        val viewModel = ExerciseViewModel(
            exerciseId = 5,
            exerciseService = object : ExerciseService {
                override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = flowOf(previousCourse)

                override suspend fun getExerciseDetails(exerciseId: Long): NetworkResponse<Exercise> =
                    NetworkResponse.Response(TextExercise(id = exerciseId, course = Course(id = 2)))
            },
            liveParticipationService = object : LiveParticipationService {
                override val personalSubmissionUpdater: Flow<Result> = emptyFlow()

                override fun getLatestPendingSubmissionByParticipationIdFlow(
                    participationId: Long,
                    exerciseId: Long,
                    personal: Boolean,
                    fetchPending: Boolean
                ): Flow<LiveParticipationService.ProgrammingSubmissionStateData?> = emptyFlow()

                override fun subscribeForParticipationChanges(): Flow<StudentParticipation> = emptyFlow()
            },
            courseExerciseService = object : CourseExerciseService {
                override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = flowOf(previousCourse)

                override suspend fun startExercise(exerciseId: Long): NetworkResponse<Participation> =
                    error("Not used")
            },
            channelService = channelService,
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus = flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            }
        )

        runBlocking { withTimeout(5_000) { viewModel.channelDataState.filterSuccess().first() } }

        assertEquals(listOf(2L), requestedCourses)
    }
}
