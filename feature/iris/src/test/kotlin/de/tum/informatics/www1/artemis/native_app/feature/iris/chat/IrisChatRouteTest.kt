package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import android.content.Context
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.navigation.toRoute
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class IrisChatRouteTest {

    @Test
    fun `the context and the draft reach the chat unchanged`() {
        val context = IrisContext(IrisChatMode.Lecture, 7, "A/B? 50% & \"C\" #1 {ä}")
        val navController = NavHostController(ApplicationProvider.getApplicationContext<Context>()).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
        }
        navController.graph = navController.createGraph(startDestination = "start") {
            composable("start") { }
            irisChat(navController, onOpenDestination = {})
        }

        navController.navigateToIrisChat(courseId = 3, sessionId = 12, draft = "a/b?c=%20&d", context = context)

        val route: IrisChatRoute = navController.currentBackStackEntry!!.toRoute()
        assertEquals("a/b?c=%20&d", route.draft)
        assertEquals(context, Json.decodeFromString(route.context!!))
    }
}
