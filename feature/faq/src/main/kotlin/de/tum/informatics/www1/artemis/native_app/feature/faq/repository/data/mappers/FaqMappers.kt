package de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.mappers

import android.graphics.Color
import androidx.core.graphics.toColorInt
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.Faq
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.FaqCategory
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.FaqState
import de.tum.informatics.www1.artemis.native_app.feature.faq.service.remote.FaqDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json


internal fun FaqDto.toFaq() = Faq(
    id = id,
    questionTitle = questionTitle,
    questionAnswer = questionAnswer,
    categories = categories?.mapNotNull { faqCategoryFromString(it) } ?: emptyList(),
    faqState = FaqState.entries.firstOrNull { it.name == faqState }
)

private val categoryJson = Json { ignoreUnknownKeys = true }

/**
 * @return null if the category cannot be read or has no name. One broken category must not hide the FAQ.
 */
private fun faqCategoryFromString(string: String): FaqCategory? {
    val dto = try {
        categoryJson.decodeFromString<FaqCategoryDto>(string)
    } catch (_: SerializationException) {
        return null
    }
    if (dto.category.isNullOrBlank()) return null

    val color: Color = Color.valueOf(colorIntFromString(dto.color))

    return FaqCategory(
        name = dto.category,
        color = color
    )
}

private fun colorIntFromString(string: String?): Int {
    if (string.isNullOrEmpty()) return Color.GRAY

    return try {
        string.toColorInt()
    } catch (_: IllegalArgumentException) {
        Color.GRAY
    }
}

@Serializable
private data class FaqCategoryDto(
    val color: String? = null,
    val category: String? = null
)