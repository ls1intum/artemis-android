package de.tum.informatics.www1.artemis.native_app.core.data.service.network

import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.LoggedInBasedService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision

interface AccountDataService : LoggedInBasedService {

    suspend fun getAccountData(): NetworkResponse<Account>

    suspend fun getCachedAccountData(): Account?

    /**
     * Saves the decision on the use of AI on the server. Runs to its end once started, also if the caller is cancelled.
     */
    suspend fun updateAiSelection(selection: AiSelectionDecision): AiSelectionUpdateResult
}
