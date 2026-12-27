package de.tum.informatics.www1.artemis.native_app.feature.lectureview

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
class LectureDeeplinkTest {
    private lateinit var navController: NavHostController

    @Before
    fun setUp() {
        navController = NavHostController(ApplicationProvider.getApplicationContext()).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
        }
        navController.graph = navController.createGraph(startDestination = "start") {
            composable("start") { }
            lecture(onViewExercise = { })
        }
    }

    @Test
    fun `lecture links open the unit and page in the form of the app and of the web client`() {
        listOf(
            "artemis://lectures/3?lectureUnitId=7&page=2",
            "artemis://lectures/3?unit=7&page=2",
            "artemis://courses/1/lectures/3?lectureUnitId=7&page=2",
            "artemis://courses/1/lectures/3?unit=7&page=2"
        ).forEach { link ->
            navController.popBackStack("start", inclusive = false)

            navController.navigate(Uri.parse(link))

            assertEquals(3L, argument("lectureId"), link)
            assertEquals(7L, argument("lectureUnitId"), link)
            assertEquals(2, argument("page"), link)
        }
    }

    @Test
    fun `lecture link without a unit opens the lecture`() {
        navController.navigate(Uri.parse("artemis://courses/1/lectures/3"))

        assertEquals(3L, argument("lectureId"))
        assertEquals(null, argument("lectureUnitId"))
    }

    private fun argument(name: String): Any? = navController.currentBackStackEntry?.arguments?.get(name)
}
