package de.tum.informatics.www1.artemis.native_app.feature.faq.service.remote

import kotlinx.serialization.Serializable

/**
 * The server leaves out empty values, so only the id is certain to be there.
 */
@Serializable
data class FaqDto(
    val id: Long,
    val questionTitle: String = "",
    val questionAnswer: String = "",
    val categories: List<String>? = null,
    val faqState: String? = null,
)