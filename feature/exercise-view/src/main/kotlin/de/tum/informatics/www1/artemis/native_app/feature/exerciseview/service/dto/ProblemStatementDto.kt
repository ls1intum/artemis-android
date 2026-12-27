package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class RenderProblemStatementDto(
    val markdown: String,
    val testResults: List<TestResult>,
    val locale: String,
    val darkMode: Boolean,
    val includeJs: Boolean,
    val includeCss: Boolean,
    val inlineImages: Boolean
) {
    @Serializable
    data class TestResult(
        val testId: Long,
        val testName: String,
        val passed: Boolean,
        val message: String?,
        val credits: Double?
    )
}

@Serializable
internal data class RenderedProblemStatementDto(val html: String? = null)

/** The feedback of a result, as far as it belongs to a test. */
@Serializable
internal data class TestFeedbackDto(
    val positive: Boolean? = null,
    val detailText: String? = null,
    val credits: Double? = null,
    val testCase: TestCase? = null
) {
    @Serializable
    data class TestCase(
        val id: Long? = null,
        val testName: String? = null
    )
}
