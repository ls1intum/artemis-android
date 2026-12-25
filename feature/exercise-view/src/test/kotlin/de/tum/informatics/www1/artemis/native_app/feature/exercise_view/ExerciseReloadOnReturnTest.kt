package de.tum.informatics.www1.artemis.native_app.feature.exerciseview

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseReloadOnReturnTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `exercise is reloaded once after returning from the text editor`() {
        var reloads = 0
        compose.setContent {
            val navController = rememberNavController()
            NavHost(navController, startDestination = "home") {
                composable("home") { homeEntry ->
                    ReloadExerciseOnReturn(homeEntry) { reloads++ }
                    Column {
                        TextButton(onClick = { navController.navigate("editor") }) { Text("Open editor") }
                        TextButton(onClick = { navController.navigate("result") }) { Text("Open result") }
                    }
                }
                composable("editor") {
                    RequestExerciseReloadOnReturn(navController)
                    TextButton(onClick = { navController.navigateUp() }) { Text("Leave editor") }
                }
                composable("result") {
                    TextButton(onClick = { navController.navigateUp() }) { Text("Leave result") }
                }
            }
        }

        compose.onNodeWithText("Open editor").performClick()
        compose.onNodeWithText("Leave editor").assertExists()
        compose.runOnIdle { assertEquals(0, reloads) }

        compose.onNodeWithText("Leave editor").performClick()
        compose.runOnIdle { assertEquals(1, reloads) }

        compose.onNodeWithText("Open result").performClick()
        compose.onNodeWithText("Leave result").performClick()
        compose.runOnIdle { assertEquals(1, reloads) }
    }
}
