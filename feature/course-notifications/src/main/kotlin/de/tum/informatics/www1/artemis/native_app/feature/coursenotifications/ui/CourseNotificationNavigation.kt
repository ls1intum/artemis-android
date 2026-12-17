package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui

import androidx.core.net.toUri
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.toRoute
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CourseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.animatedComposable
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.CourseNotificationListScreen
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.settings.CourseNotificationSettingsScreen
import kotlinx.serialization.Serializable
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf


@Serializable
private data class CourseNotificationSettingRoute(val courseId: Long)

@Serializable
internal data class CourseNotificationListRoute(val courseId: Long)

fun NavController.navigateToCourseNotification(courseId: Long) {
    navigate(CourseNotificationSettingRoute(courseId))
}

fun NavController.navigateToCourseNotificationList(courseId: Long) {
    navigate(CourseNotificationListRoute(courseId))
}

/**
 * Closes the notification list and opens the target of a notification, like tapping the push notification does.
 * A notification that targets the course the list was opened from just closes the list.
 * Does nothing once the list is no longer on top, e.g. on a second tap while the list is closing.
 */
internal fun NavController.openNotificationDeeplink(courseId: Long, deeplink: String) {
    if (currentBackStackEntry?.destination?.hasRoute<CourseNotificationListRoute>() != true) return

    navigateUp()
    if (deeplink == CourseDeeplinks.ToCourse.inAppLink(courseId)) return

    try {
        navigate(deeplink.toUri())
    } catch (_: IllegalArgumentException) {
        // The link does not match any destination of the app, the course stays open.
    }
}

fun NavGraphBuilder.courseNotificationScreen(
    navController: NavController,
) {
    animatedComposable<CourseNotificationSettingRoute> { backStackEntry ->
        val route: CourseNotificationSettingRoute = backStackEntry.toRoute()

        CourseNotificationSettingsScreen(
            viewModel =  koinViewModel { parametersOf(route.courseId) },
            onNavigateBack = navController::navigateUp,
        )
    }

    animatedComposable<CourseNotificationListRoute> { backStackEntry ->
        val route: CourseNotificationListRoute = backStackEntry.toRoute()

        CourseNotificationListScreen(
            viewModel = koinViewModel { parametersOf(route.courseId) },
            onNavigateBack = navController::navigateUp,
            onOpenSettings = { navController.navigateToCourseNotification(route.courseId) },
            onOpenDeeplink = { deeplink -> navController.openNotificationDeeplink(route.courseId, deeplink) }
        )
    }
}
