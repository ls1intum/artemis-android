package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Runs on a device because the renderer is native code. */
class ModelReviewCanvasTest {
    @get:Rule
    val compose = createComposeRule()

    private val model = InstrumentationRegistry.getInstrumentation().context.assets.open("class-diagram.json").bufferedReader().use { it.readText() }
    private val animal = "550e8400-e29b-41d4-a716-446655440001"

    @Test
    fun tapSelectsFeedbackAtAnyZoom() {
        val diagram = runBlocking { AssessedDiagram.render(model, false)!! }
        val edge = diagram.regions.first { it.points.isNotEmpty() }
        val feedback = listOf(
            ReviewFeedback(reference = "Class:$animal", credits = 1.0),
            ReviewFeedback(reference = "ClassAttribute:a1", credits = -1.0),
            ReviewFeedback(reference = "Relationship:${edge.id}", credits = -1.0),
        )
        var selected by mutableStateOf<String?>(null)
        compose.setContent { ModelReviewCanvas(model, feedback, selected) { selected = it } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(TEST_TAG_MODEL_CANVAS).fetchSemanticsNodes().isNotEmpty() }

        val attribute = diagram.regions.first { it.id == "a1" }.rect!!
        val header = diagram.regions.first { it.id == animal }.rect!!
        tap(diagram, attribute.x + attribute.width / 2, attribute.y + attribute.height / 2)
        assertEquals("ClassAttribute:a1", selected)
        tap(diagram, header.x + header.width / 2, header.y + 15)
        assertEquals("Class:$animal", selected)
        Thread.sleep(1_000)
        compose.waitForIdle()
        save("diagram-android")

        val target = position(diagram, attribute.x + attribute.width / 2, attribute.y + attribute.height / 2)
        compose.onNodeWithTag(TEST_TAG_MODEL_CANVAS).performTouchInput {
            down(target); up(); advanceEventTime(100); down(target); up()
        }
        compose.mainClock.advanceTimeBy(1_000)
        // A double tap zooms around the finger, so the attribute stays under it.
        compose.onNodeWithTag(TEST_TAG_MODEL_CANVAS).performTouchInput { down(target); up() }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals("ClassAttribute:a1", selected)
        Thread.sleep(1_000)
        compose.waitForIdle()
        save("diagram-android-zoomed")
    }

    @Test
    fun referencesResolveWithAndWithoutTypePrefix() = runBlocking {
        val diagram = AssessedDiagram.render(classModel("a:b"), false)!!
        assertEquals("a:b", diagram.regionFor("Class:a:b")?.id)
        assertEquals("a:b", diagram.regionFor("a:b")?.id)
        assertNull(diagram.regionFor("Class:b"))
    }

    @Test
    fun smallDiagramIsNotEnlarged() {
        val small = classModel("a")
        val diagram = runBlocking { AssessedDiagram.render(small, false)!! }
        var selected by mutableStateOf<String?>(null)
        compose.setContent { ModelReviewCanvas(small, listOf(ReviewFeedback(reference = "a", credits = 1.0)), selected) { selected = it } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(TEST_TAG_MODEL_CANVAS).fetchSemanticsNodes().isNotEmpty() }
        val shape = diagram.regions.first().rect!!
        // The corner of the class is only hit if the diagram has its original size.
        tap(diagram, shape.x + 2, shape.y + 2)
        assertEquals("a", selected)
    }

    @Test
    fun invalidModelIsRejected() = runBlocking {
        assertNull(AssessedDiagram.render("{}", false))
    }

    private fun classModel(id: String) =
        """{"version":"4.0.0","id":"x","title":"t","type":"ClassDiagram","edges":[],"nodes":[{"id":"$id","type":"class","position":{"x":0,"y":0},"width":160,"height":100,"data":{"name":"A","attributes":[],"methods":[]}}]}"""

    private fun position(diagram: AssessedDiagram, x: Float, y: Float): Offset {
        val size = compose.onNodeWithTag(TEST_TAG_MODEL_CANVAS).fetchSemanticsNode().size
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        val scale = minOf(size.width / diagram.width, size.height / diagram.height, density)
        return Offset((size.width - diagram.width * scale) / 2 + x * scale, (size.height - diagram.height * scale) / 2 + y * scale)
    }

    private fun tap(diagram: AssessedDiagram, x: Float, y: Float) {
        val point = position(diagram, x, y)
        compose.onNodeWithTag(TEST_TAG_MODEL_CANVAS).performTouchInput { down(point); up() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun save(name: String) {
        val directory = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)!!
        File(directory, "$name.png").outputStream().use {
            compose.onNodeWithTag(TEST_TAG_MODEL_CANVAS).captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
