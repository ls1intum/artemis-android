package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.impl

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.cookieAuth
import de.tum.informatics.www1.artemis.native_app.core.data.performNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.StudentReviewHttpException
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.LoggedInBasedServiceImpl
import de.tum.informatics.www1.artemis.native_app.core.data.service.queryOrPost
import de.tum.informatics.www1.artemis.native_app.core.data.service.studentReviewGet
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement.ProblemStatement
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.ProblemStatementService
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.dto.RenderProblemStatementDto
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.dto.RenderedProblemStatementDto
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.dto.TestFeedbackDto
import io.ktor.client.call.body
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType

// The server refuses requests beyond these limits.
private const val MAX_TEST_RESULTS = 100
private const val MAX_TEST_NAME_LENGTH = 500
private const val MAX_TEST_MESSAGE_LENGTH = 5000

private val testIdRegex = Regex("<testid>(\\d+)</testid>")

class ProblemStatementServiceImpl(
    ktorProvider: KtorProvider,
    artemisContextProvider: ArtemisContextProvider,
) : LoggedInBasedServiceImpl(ktorProvider, artemisContextProvider), ProblemStatementService {

    override suspend fun render(problemStatement: ProblemStatement): NetworkResponse<String> {
        val session = artemisContext()
        return performNetworkCall {
            val request = RenderProblemStatementDto(
                markdown = problemStatement.markdown,
                testResults = loadTestResults(session, problemStatement),
                locale = problemStatement.language,
                darkMode = problemStatement.darkMode,
                // Formulas and the feedback of a task need the scripts of the server.
                includeJs = true,
                includeCss = true,
                inlineImages = false
            )
            val client = ktorProvider.ktorClient.config {
                followRedirects = false
                expectSuccess = true
            }
            try {
                client.queryOrPost(session.serverUrl) {
                    url { appendPathSegments(*Api.Exercise.path, "problem-statement", "render") }
                    contentType(ContentType.Application.Json)
                    cookieAuth(session.authToken)
                    setBody(request)
                }.body<RenderedProblemStatementDto>().html.orEmpty()
            } finally {
                client.close()
            }
        }
    }

    private suspend fun loadTestResults(
        session: ArtemisContext.LoggedIn,
        problemStatement: ProblemStatement
    ): List<RenderProblemStatementDto.TestResult> {
        val result = problemStatement.result ?: return emptyList()
        val testIds = testIdRegex.findAll(problemStatement.markdown)
            .mapNotNull { it.groupValues[1].toLongOrNull() }
            .toSet()
        if (testIds.isEmpty()) return emptyList()

        val feedbacks = try {
            ktorProvider.studentReviewGet<List<TestFeedbackDto>>(
                session.serverUrl,
                session.authToken,
                "api",
                "assessment",
                "participations",
                result.participationId.toString(),
                "results",
                result.resultId.toString(),
                "details"
            )
        } catch (_: StudentReviewHttpException) {
            // The server does not show the details of every result. The statement can still be read.
            return emptyList()
        }

        val testResults = if (feedbacks.isEmpty() && result.isSuccessful) {
            // As in the web client, a successful result without feedback has passed all tests.
            testIds.map { RenderProblemStatementDto.TestResult(it, it.toString(), true, null, null) }
        } else {
            feedbacks.mapNotNull { it.toTestResult(testIds) }
        }
        return testResults
            .distinctBy { it.testId }
            .sortedBy { it.passed }
            .take(MAX_TEST_RESULTS)
    }

    private fun TestFeedbackDto.toTestResult(testIds: Set<Long>): RenderProblemStatementDto.TestResult? {
        val testId = testCase?.id?.takeIf { it in testIds } ?: return null
        val passed = positive ?: return null
        return RenderProblemStatementDto.TestResult(
            testId = testId,
            testName = (testCase.testName ?: testId.toString()).take(MAX_TEST_NAME_LENGTH),
            passed = passed,
            message = detailText?.take(MAX_TEST_MESSAGE_LENGTH),
            credits = credits
        )
    }
}
