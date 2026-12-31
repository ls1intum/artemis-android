package de.tum.informatics.www1.artemis.native_app.android.ui

import android.content.Context
import android.widget.Toast
import androidx.core.net.toUri
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import de.tum.informatics.www1.artemis.native_app.android.ui.share_picker.sharePicker
import de.tum.informatics.www1.artemis.native_app.core.ui.R as CoreUiR
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.CourseNotificationListSheet
import de.tum.informatics.www1.artemis.native_app.feature.courseregistration.courseRegistration
import de.tum.informatics.www1.artemis.native_app.feature.courseregistration.navigateToCourseRegistration
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.course
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.navigateToCourse
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.navigateToCourseConversation
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.navigateToCourseFaq
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.dashboard
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.navigateToDashboard
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.ExerciseScreenRoute
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.ExerciseViewDestination
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.ExerciseViewMode
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.exercise
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.navigateToExercise
import de.tum.informatics.www1.artemis.native_app.feature.faq.ui.detail.faqDetail
import de.tum.informatics.www1.artemis.native_app.feature.faq.ui.detail.navigateToFaqDetail
import de.tum.informatics.www1.artemis.native_app.feature.force_update.ui.updateNavGraph
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.chat.irisChat
import de.tum.informatics.www1.artemis.native_app.feature.iris.chat.navigateToIrisChat
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.completeLectureMediaReference
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.lecture
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.navigateToLecture
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.navigateToLectureSlide
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.navigateToLectureUnit
import de.tum.informatics.www1.artemis.native_app.feature.login.LoginScreenRoute
import de.tum.informatics.www1.artemis.native_app.feature.login.loginNavGraph
import de.tum.informatics.www1.artemis.native_app.feature.quiz.QuizType
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.navigateToQuizParticipation
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.quizParticipation
import de.tum.informatics.www1.artemis.native_app.feature.quiz.training.navigateToQuizTraining
import de.tum.informatics.www1.artemis.native_app.feature.quiz.training.quizTraining
import de.tum.informatics.www1.artemis.native_app.feature.quiz.view_result.navigateToQuizResult
import de.tum.informatics.www1.artemis.native_app.feature.quiz.view_result.quizResults
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultTarget
import de.tum.informatics.www1.artemis.native_app.feature.settings.ui.navigateToAiExperience
import de.tum.informatics.www1.artemis.native_app.feature.settings.ui.navigateToSettings
import de.tum.informatics.www1.artemis.native_app.feature.settings.ui.settingsNavGraph

fun NavGraphBuilder.rootNavGraph(
    navController: NavController,
    onDisplayThirdPartyLicenses: () -> Unit,
    onOpenPlayStore: () -> Unit,
    onSkipUpdate: () -> Unit,
) {
    val onNavigateToTextExerciseParticipation = { exerciseId: Long, participationId: Long ->
        navController.navigateToExercise(
            exerciseId = exerciseId,
            viewMode = ExerciseViewMode.TextParticipation(participationId),
        ) {}
    }

    val onNavigateToExerciseResultView = { exerciseId: Long ->
        navController.navigateToExercise(
            exerciseId = exerciseId,
            viewMode = ExerciseViewMode.ViewResult,
        ) {}
    }

    val onParticipateInQuiz = { courseId: Long, exerciseId: Long, isPractice: Boolean ->
        navController.navigateToQuizParticipation(
            courseId,
            exerciseId,
            if (isPractice) QuizType.Practice else QuizType.Live,
        )
    }

    val onClickViewQuizResults = { courseId: Long, exerciseId: Long ->
        navController.navigateToQuizResult(courseId, exerciseId)
    }

    val onOpenIrisDestination = { destination: IrisDestination ->
        when (destination) {
            is IrisDestination.Exercise -> navController.navigateToExercise(
                exerciseId = destination.exerciseId,
                showSideBarIcon = false,
                viewMode = ExerciseViewMode.Overview,
            ) {}

            is IrisDestination.Lecture -> navController.navigateToLecture(
                lectureId = destination.lectureId,
                courseId = destination.courseId,
            ) {}

            is IrisDestination.LectureUnit -> navController.navigateToLectureUnit(
                courseId = destination.courseId,
                lectureId = destination.lectureId,
                lectureUnitId = destination.lectureUnitId,
                page = destination.page,
            )

            is IrisDestination.Slide -> navController.navigateToLectureSlide(
                courseId = destination.courseId,
                lectureUnitId = destination.lectureUnitId,
                slideNumber = destination.number,
            )
        }
    }

    val onNavigateToSearchResult = { target: SearchResultTarget ->
        when (target) {
            is SearchResultTarget.Exercise -> navController.navigateToExercise(
                exerciseId = target.exerciseId,
                showSideBarIcon = false,
                viewMode = ExerciseViewMode.Overview,
            ) {}

            is SearchResultTarget.Lecture -> navController.navigateToLecture(
                lectureId = target.lectureId,
                courseId = target.courseId,
            ) {}

            is SearchResultTarget.Faq -> navController.navigateToCourseFaq(target.courseId)

            is SearchResultTarget.Conversation -> navController.navigateToCourseConversation(
                courseId = target.courseId,
                conversationId = target.conversationId,
            )
        }
    }

    loginNavGraph(
        onFinishedLoginFlow = { deepLink ->
            if (deepLink == null) {
                // Navigate to the course overview and remove the login screen from the navigation
                // stack.
                navController.navigateToDashboard {
                    popUpTo<LoginScreenRoute> {
                        inclusive = true
                    }
                }
            } else {
                navController.navigateToContinuationAfterLogin(deepLink)
            }
        },
        onRequestOpenSettings = {
            navController.navigateToSettings {}
        },
    )

    dashboard(
        onOpenSettings = {
            navController.navigateToSettings {}
        },
        onClickRegisterForCourse = {
            navController.navigateToCourseRegistration {}
        },
        onViewCourse = { courseId ->
            navController.navigateToCourse(courseId) {}
        },
        onNavigateToSearchResult = onNavigateToSearchResult,
    )

    courseRegistration(
        onRegisteredInCourse = { courseId ->
            navController.navigateUp()
            navController.navigateToCourse(courseId) {}
        }
    )

    course(
        onNavigateToExercise = { exerciseId ->
            navController.navigateToExercise(
                exerciseId = exerciseId,
                showSideBarIcon = false,
                viewMode = ExerciseViewMode.Overview,
            ) {}
        },
        onNavigateToExerciseResultView = onNavigateToExerciseResultView,
        onNavigateToTextExerciseParticipation = onNavigateToTextExerciseParticipation,
        onParticipateInQuiz = onParticipateInQuiz,
        onViewQuizResults = onClickViewQuizResults,
        onQuizTraining = navController::navigateToQuizTraining,
        onNavigateToLecture = { courseId, lectureId ->
            navController.navigateToLecture(
                lectureId = lectureId,
                courseId = courseId,
            ) {}
        },
        onNavigateToFaq = { courseId, faqId ->
            navController.navigateToFaqDetail(courseId, faqId) {}
        },
        onNavigateToIrisChat = { courseId, sessionId, draft ->
            navController.navigateToIrisChat(courseId, sessionId, draft)
        },
        onOpenIrisDestination = onOpenIrisDestination,
        onOpenAiExperience = navController::navigateToAiExperience,
        onNavigateBack = navController::navigateUp,
        notificationSheet = { courseId, onDismissRequest ->
            CourseNotificationListSheet(
                courseId = courseId,
                navController = navController,
                onDismissRequest = onDismissRequest
            )
        },
        onNavigateToSearchResult = onNavigateToSearchResult,
    )

    exercise(
        onNavigateBack = navController::navigateUp,
        onParticipateInQuiz = onParticipateInQuiz,
        onClickViewQuizResults = onClickViewQuizResults,
    )

    lecture(
        onReferencePageOpened = { entryId ->
            navController.completeLectureMediaReference(entryId)
        },
        onViewExercise = { exerciseId ->
            navController.navigateToExercise(
                exerciseId,
                showSideBarIcon = false,
                ExerciseViewMode.Overview,
            ) {}
        },
    )

    faqDetail()

    irisChat(navController, onOpenIrisDestination)

    quizParticipation(
        onLeaveQuiz = {
            val previousBackStackEntry = navController.previousBackStackEntry
            if (previousBackStackEntry?.destination?.hasRoute<ExerciseScreenRoute>() == true) {
                previousBackStackEntry.savedStateHandle[
                        ExerciseViewDestination.REQUIRE_RELOAD_KEY] = true
            }
            navController.navigateUp()
        }
    )

    quizResults()
    quizTraining()

    settingsNavGraph(
        navController = navController,
        onDisplayThirdPartyLicenses = onDisplayThirdPartyLicenses,
    )

    updateNavGraph(
        onOpenPlayStore = onOpenPlayStore,
        onSkipUpdate = onSkipUpdate,
    )

    sharePicker(navController = navController)
}

/**
 * Opens the link that the login was started for on top of the dashboard, so that going back from it ends on the
 * dashboard instead of the login screen.
 */
internal fun NavController.navigateToContinuationAfterLogin(deepLink: String) {
    navigateToDashboard {
        popUpTo(graph.id) {
            inclusive = true
        }
    }
    try {
        navigate(deepLink.toUri())
    } catch (_: IllegalArgumentException) {
        // The link does not match any destination of the app, the dashboard stays open.
        showLinkCannotBeOpened(context)
    }
}

internal fun showLinkCannotBeOpened(context: Context) {
    Toast.makeText(context, CoreUiR.string.link_cannot_be_opened, Toast.LENGTH_LONG).show()
}
