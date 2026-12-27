package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.toRoute
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.NavigationBackButton
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.animatedComposable
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class IrisChatRoute(
    val courseId: Long,
    val sessionId: Long,
    /** A question to start with. It is not sent automatically. */
    val draft: String? = null,
    /** An [IrisContext] to start with, as JSON. */
    val context: String? = null
)

fun NavController.navigateToIrisChat(
    courseId: Long,
    sessionId: Long,
    draft: String? = null,
    context: IrisContext? = null
) {
    navigate(IrisChatRoute(courseId, sessionId, draft, context?.let(Json::encodeToString)))
}

fun NavGraphBuilder.irisChat(navController: NavController, onOpenDestination: (IrisDestination) -> Unit) {
    animatedComposable<IrisChatRoute> { backStackEntry ->
        val route: IrisChatRoute = backStackEntry.toRoute()
        val context = remember(route) { route.context?.let { Json.decodeFromString<IrisContext>(it) } }

        val artemisContextProvider = LocalArtemisContextProvider.current
        LaunchedEffect(route.courseId) {
            artemisContextProvider.setCourseId(route.courseId)
        }

        IrisChatScreen(
            modifier = Modifier.fillMaxSize(),
            courseId = route.courseId,
            sessionId = route.sessionId,
            draft = route.draft,
            context = context,
            navigationIcon = { NavigationBackButton() },
            onOpenChat = { sessionId, draft ->
                navController.navigate(IrisChatRoute(route.courseId, sessionId, draft)) {
                    // A new chat takes the place of the chat it was opened from.
                    popUpTo<IrisChatRoute> { inclusive = true }
                }
            },
            onOpenDestination = onOpenDestination,
            onDeleted = navController::navigateUp,
            onTitleChange = {}
        )
    }
}
