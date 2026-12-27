package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service

import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.LoggedInBasedService
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement.ProblemStatement

interface ProblemStatementService : LoggedInBasedService {

    /**
     * @return the problem statement as an HTML document that shows the tasks with the test results of the student
     */
    suspend fun render(problemStatement: ProblemStatement): NetworkResponse<String>
}
