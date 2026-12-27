package de.tum.informatics.www1.artemis.native_app.feature.exerciseview

import android.net.Uri
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseDeeplinkTest {
    private lateinit var navController: NavHostController

    @Before
    fun setUp() {
        navController = NavHostController(ApplicationProvider.getApplicationContext()).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
        }
        navController.graph = navController.createGraph(startDestination = "start") {
            composable("start") { }
            exercise(
                onNavigateBack = { },
                onParticipateInQuiz = { _, _, _ -> },
                onClickViewQuizResults = { _, _ -> }
            )
        }
    }

    @Test
    fun `exercise links open the exercise with and without its type`() {
        listOf(
            "artemis://courses/1/exercises/5",
            "artemis://courses/1/exercises/text-exercises/5",
            "artemis://courses/1/exercises/file-upload-exercises/5"
        ).forEach { link ->
            navController.popBackStack("start", inclusive = false)

            navController.navigate(Uri.parse(link))

            assertEquals(5L, argument("exerciseId"), link)
        }
    }

    private fun argument(name: String): Any? = navController.currentBackStackEntry?.arguments?.get(name)
}
