package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.toRoute
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.NavigationBackButton
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.animatedComposable
import kotlinx.serialization.Serializable

@Serializable
private data class IrisChatRoute(
    val courseId: Long,
    val sessionId: Long,
    /** A question to start with. It is not sent automatically. */
    val draft: String? = null
)

fun NavController.navigateToIrisChat(courseId: Long, sessionId: Long, draft: String?) {
    navigate(IrisChatRoute(courseId, sessionId, draft)) {
        // A new chat takes the place of the chat it was opened from.
        popUpTo<IrisChatRoute> { inclusive = true }
    }
}

fun NavGraphBuilder.irisChat(navController: NavController) {
    animatedComposable<IrisChatRoute> { backStackEntry ->
        val route: IrisChatRoute = backStackEntry.toRoute()

        val artemisContextProvider = LocalArtemisContextProvider.current
        LaunchedEffect(route.courseId) {
            artemisContextProvider.setCourseId(route.courseId)
        }

        IrisChatScreen(
            modifier = Modifier.fillMaxSize(),
            courseId = route.courseId,
            sessionId = route.sessionId,
            draft = route.draft,
            navigationIcon = { NavigationBackButton() },
            onOpenChat = { sessionId, draft -> navController.navigateToIrisChat(route.courseId, sessionId, draft) },
            onDeleted = navController::navigateUp,
            onTitleChange = {}
        )
    }
}
