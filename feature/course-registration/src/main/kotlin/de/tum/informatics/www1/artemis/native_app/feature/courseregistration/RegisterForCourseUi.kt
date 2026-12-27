package de.tum.informatics.www1.artemis.native_app.feature.courseregistration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.ui.AwaitDeferredCompletion
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.EmptyListHint
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CourseItemPreview
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.util.CourseUtil
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.NavigationBackButton
import de.tum.informatics.www1.artemis.native_app.core.ui.getWindowSizeClass
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.MarkdownText
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.animatedComposable
import kotlinx.coroutines.Deferred
import kotlinx.serialization.Serializable
import org.koin.androidx.compose.koinViewModel

internal const val TEST_TAG_REGISTRABLE_COURSE_LIST = "registrable course list"

internal fun testTagForRegistrableCourse(courseId: Long) = "registrableCourse$courseId"

@Serializable
internal data object CourseRegistrationScreenRoute

fun NavController.navigateToCourseRegistration(builder: NavOptionsBuilder.() -> Unit) {
    navigate(CourseRegistrationScreenRoute, builder)
}

fun NavGraphBuilder.courseRegistration(
    onRegisteredInCourse: (courseId: Long) -> Unit
) {
    animatedComposable<CourseRegistrationScreenRoute> {
        RegisterForCourseScreen(
            modifier = Modifier.fillMaxSize(),
            viewModel = koinViewModel(),
            onRegisteredInCourse = onRegisteredInCourse
        )
    }
}

@Composable
internal fun RegisterForCourseScreen(
    modifier: Modifier,
    viewModel: RegisterForCourseViewModel = koinViewModel(),
    onRegisteredInCourse: (courseId: Long) -> Unit
) {
    val courses by viewModel.registrableCourses.collectAsState()

    var signUpCandidate: Course? by remember { mutableStateOf(null) }
    var displayRegistrationFailedDialog: Boolean by rememberSaveable { mutableStateOf(false) }

    var courseRegistrationDeferred: Deferred<Long?>? by remember { mutableStateOf(null) }

    AwaitDeferredCompletion(courseRegistrationDeferred) { courseId ->
        if (courseId != null) {
            onRegisteredInCourse(courseId)
        } else {
            displayRegistrationFailedDialog = true
        }

        signUpCandidate = null
        courseRegistrationDeferred = null
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(id = R.string.course_registration_title)) },
                navigationIcon = { NavigationBackButton() }
            )
        }
    ) { padding ->
        RegisterForCourseContent(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                .padding(horizontal = Spacings.ScreenHorizontalSpacing),
            courses = courses,
            reloadCourses = viewModel::reloadRegistrableCourses,
            onClickSignup = { course ->
                signUpCandidate = course
            }
        )

        signUpCandidate?.let { candidate ->
            AlertDialog(
                onDismissRequest = { signUpCandidate = null },
                confirmButton = {
                    Button(
                        onClick = {
                            courseRegistrationDeferred = viewModel.registerInCourse(candidate)
                        }
                    ) {
                        Text(text = stringResource(id = R.string.course_registration_sign_up_dialog_positive_button))
                    }
                },
                text = {
                    if (candidate.enrollmentConfirmationMessage.isNotBlank()) {
                        MarkdownText(markdown = candidate.enrollmentConfirmationMessage)
                    } else {
                        Text(text = stringResource(id = R.string.course_registration_sign_up_dialog_message))
                    }
                },
                title = if (candidate.enrollmentConfirmationMessage.isBlank()) {
                    { Text(text = CourseUtil.getDisplayTitle(candidate)) }
                } else null
            )
        }

        if (displayRegistrationFailedDialog) {
            AlertDialog(
                onDismissRequest = { displayRegistrationFailedDialog = false },
                title = { Text(text = stringResource(id = R.string.course_registration_sign_up_failed_dialog_title)) },
                text = { Text(text = stringResource(id = R.string.course_registration_sign_up_failed_dialog_message)) },
                confirmButton = {
                    TextButton(onClick = {
                        displayRegistrationFailedDialog = false
                    }) {
                        Text(text = stringResource(id = R.string.course_registration_sign_up_failed_dialog_positive))
                    }
                }
            )
        }
    }
}

@Composable
private fun RegisterForCourseContent(
    modifier: Modifier,
    courses: DataState<List<SemesterCourses>>,
    reloadCourses: () -> Unit,
    onClickSignup: (Course) -> Unit
) {
    BasicDataStateUi(
        modifier = modifier,
        dataState = courses,
        loadingText = stringResource(id = R.string.course_registration_loading_courses_loading),
        failureText = stringResource(id = R.string.course_registration_loading_courses_failed),
        retryButtonText = stringResource(id = R.string.course_registration_loading_courses_try_again),
        onClickRetry = reloadCourses
    ) { data ->
        val windowSizeClass = getWindowSizeClass()
        val columnCount = CourseUtil.computeCourseColumnCount(windowSizeClass)

        if(data.isEmpty()) {
            EmptyListHint(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacings.ScreenHorizontalSpacing)
                    .align(Alignment.Center),
                hint = stringResource(id = R.string.course_registration_no_courses),
                painter =  painterResource(id = de.tum.informatics.www1.artemis.native_app.core.ui.R.drawable.enroll)
            )
        }

        LazyVerticalGrid(
            modifier = Modifier
                .fillMaxSize()
                .testTag(TEST_TAG_REGISTRABLE_COURSE_LIST),
            columns = GridCells.Fixed(columnCount),
            contentPadding = Spacings.calculateEndOfPagePaddingValues(),
            verticalArrangement = Arrangement.spacedBy(Spacings.CourseItem.gridSpacing),
            horizontalArrangement = Arrangement.spacedBy(Spacings.CourseItem.gridSpacing),
        ) {
            data.forEach { semesterCourses ->
                item(span = { GridItemSpan(columnCount) }) {
                    Text(
                        text = semesterCourses.semester.ifEmpty {
                            stringResource(id = R.string.course_registration_no_semester)
                        },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    )
                }

                items(semesterCourses.courses, key = { it.id ?: 0L }) { course ->
                    CourseItemPreview(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(testTagForRegistrableCourse(course.id ?: 0L)),
                        course = course,
                        onClick = { onClickSignup(course) }
                    )
                }
            }
        }
    }
}
