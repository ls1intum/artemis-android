package de.tum.informatics.www1.artemis.native_app.feature.iris.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * A part of a message. Parts this version of the app does not know, or that are incomplete, are left out, so that the
 * rest of the message can still be shown.
 */
sealed interface IrisContent {

    data class Text(val markdown: String) : IrisContent

    data class ContextSwitch(
        val transition: Transition,
        val mode: IrisChatMode?,
        val entityId: Long?,
        val name: String?
    ) : IrisContent {
        enum class Transition {
            Added,
            Removed,
            Changed
        }
    }

    /**
     * Iris points at a slide, a position of a video or both. At least one of [page] and [seconds] is set.
     */
    data class PointOut(
        val lectureUnitId: Long,
        val lectureId: Long?,
        /** Counted from the start of the slides. */
        val page: Int?,
        /** The number printed on the slide. Only a label. */
        val displayPage: Int?,
        val seconds: Double?,
        val lectureUnitName: String?
    ) : IrisContent

    /**
     * @property questions never empty.
     */
    data class Quiz(val questions: List<Question>) : IrisContent {
        data class Question(
            val text: String,
            val options: List<String>
        )
    }
}

internal object IrisContentListSerializer : KSerializer<List<IrisContent>> {
    private val delegate = ListSerializer(JsonElement.serializer())

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): List<IrisContent> =
        delegate.deserialize(decoder).mapNotNull { (it as? JsonObject)?.toIrisContent() }

    override fun serialize(encoder: Encoder, value: List<IrisContent>) =
        throw UnsupportedOperationException("Messages of Iris are only received")
}

private fun JsonObject.toIrisContent(): IrisContent? {
    val attributes = this["attributes"] as? JsonObject
    return when {
        attributes == null -> string("textContent")?.takeIf { it.isNotBlank() }?.let(IrisContent::Text)
        "transition" in attributes -> attributes.toContextSwitch()
        else -> when (attributes.string("type")) {
            "pointOut" -> attributes.toPointOut()
            "mcq" -> attributes.toQuestion()?.let { IrisContent.Quiz(listOf(it)) }
            "mcq-set" -> (attributes["questions"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.toQuestion() }
                ?.takeIf { it.isNotEmpty() }
                ?.let(IrisContent::Quiz)

            else -> null
        }
    }
}

private fun JsonObject.toContextSwitch(): IrisContent.ContextSwitch? {
    val transition = when (string("transition")) {
        "added" -> IrisContent.ContextSwitch.Transition.Added
        "removed" -> IrisContent.ContextSwitch.Transition.Removed
        "changed" -> IrisContent.ContextSwitch.Transition.Changed
        else -> return null
    }
    return IrisContent.ContextSwitch(
        transition = transition,
        mode = when (string("entityMode")) {
            "COURSE_CHAT" -> IrisChatMode.Course
            "LECTURE_CHAT" -> IrisChatMode.Lecture
            "TEXT_EXERCISE_CHAT" -> IrisChatMode.TextExercise
            "PROGRAMMING_EXERCISE_CHAT" -> IrisChatMode.ProgrammingExercise
            else -> null
        },
        entityId = primitive("entityId")?.longOrNull,
        name = string("name")
    )
}

private fun JsonObject.toPointOut(): IrisContent.PointOut? {
    val parameters = this["parameters"] as? JsonObject ?: return null
    val lectureUnitId = parameters.primitive("lectureUnitId")?.longOrNull?.takeIf { it > 0 } ?: return null
    val page = parameters.primitive("page")?.intOrNull?.takeIf { it > 0 }
    val seconds = parameters.primitive("timestamp")?.doubleOrNull?.takeIf { it.isFinite() && it >= 0 }
    if (page == null && seconds == null) return null
    return IrisContent.PointOut(
        lectureUnitId = lectureUnitId,
        lectureId = parameters.primitive("lectureId")?.longOrNull,
        page = page,
        displayPage = parameters.primitive("displayPage")?.intOrNull,
        seconds = seconds,
        lectureUnitName = parameters.string("lectureUnitName")
    )
}

private fun JsonObject.toQuestion(): IrisContent.Quiz.Question? {
    val text = string("question")?.takeIf { it.isNotBlank() } ?: return null
    val options = (this["options"] as? JsonArray)?.map { (it as? JsonObject)?.string("text").orEmpty() }.orEmpty()
    if (options.size < 2 || options.any { it.isBlank() }) return null
    return IrisContent.Quiz.Question(text, options)
}

private fun JsonObject.primitive(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

private fun JsonObject.string(key: String): String? = primitive(key)?.takeIf { it.isString }?.contentOrNull
