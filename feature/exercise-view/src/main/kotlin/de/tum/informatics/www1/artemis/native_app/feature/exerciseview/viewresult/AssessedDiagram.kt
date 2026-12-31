package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult

import de.tum.cit.ase.apollon.Apollon
import de.tum.cit.ase.apollon.Diagram
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** An element of a diagram. Positions are in points from the top left corner of the page. */
@Serializable
internal data class DiagramRegion(val id: String, val kind: String, val label: String = "", val rect: Rect? = null, val points: List<Point> = emptyList()) {
    @Serializable
    data class Rect(val x: Float, val y: Float, val width: Float, val height: Float)

    @Serializable
    data class Point(val x: Float, val y: Float)
}

/** A model drawn by the Apollon renderer, with the position of each element on the page. */
internal class AssessedDiagram private constructor(private val diagram: Diagram, val regions: List<DiagramRegion>) {
    val pdf: ByteArray get() = diagram.pdf()
    val width = diagram.width().toFloat()
    val height = diagram.height().toFloat()

    fun elementAt(x: Float, y: Float, tolerance: Float): String? =
        diagram.elementAt(x.toDouble(), y.toDouble(), tolerance.toDouble()).takeIf { it.isNotEmpty() }

    /** Feedback refers to an element by its ID, usually with the element type in front: `Class:1234`. */
    fun regionFor(reference: String): DiagramRegion? =
        regions.find { it.id == reference } ?: regions.find { it.id == reference.substringAfter(':') }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Returns null if the renderer does not support the model. */
        suspend fun render(model: String, dark: Boolean): AssessedDiagram? = withContext(Dispatchers.Default) {
            try {
                val diagram = Apollon.render(model.toByteArray(), dark)
                AssessedDiagram(diagram, json.decodeFromString(diagram.regions().decodeToString()))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { // The Go binding reports every rendering error as a plain Exception.
                null
            } catch (_: LinkageError) { // The library does not contain the processor architecture of this device.
                null
            }
        }
    }
}

/**
 * Whether the student submitted a diagram without any element.
 * Models before version 4 call the nodes elements, and version 3 stores them by their ID.
 */
internal fun isEmptyModel(model: String): Boolean = try {
    val json = Json.parseToJsonElement(model) as? JsonObject
    when (val nodes = json?.get("nodes") ?: json?.get("elements")) {
        is JsonArray -> nodes.isEmpty()
        is JsonObject -> nodes.isEmpty()
        else -> false
    }
} catch (_: SerializationException) {
    false
}
