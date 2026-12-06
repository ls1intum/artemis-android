package de.tum.informatics.www1.artemis.native_app.core.data.service.network.impl

import android.content.Context
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken

/**
 * Removes the cached account data when a session ends.
 */
internal class AccountDataCacheCleanup(private val context: Context) : SessionEndCleanup {

    companion object {
        const val ID = "account_data_cache"
    }

    override val id: String = ID

    override val order: Int = 30

    override suspend fun onSessionEnded(ended: SessionToken, authToken: String?) = clearAccountDataCache(context)

    override suspend fun hardPurge() = clearAccountDataCache(context)
}
