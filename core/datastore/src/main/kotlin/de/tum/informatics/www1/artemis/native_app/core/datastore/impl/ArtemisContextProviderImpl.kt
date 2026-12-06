package de.tum.informatics.www1.artemis.native_app.core.datastore.impl

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

const val TAG = "ArtemisContextProviderImpl"

/**
 * The server and the credentials of a logged in context both come from the same [SessionGate] snapshot, so a new
 * server can never be paired with the credentials of another one.
 */
class ArtemisContextProviderImpl(
    sessionGate: SessionGate,
    serverConfigurationService: ServerConfigurationService,
    scope: CoroutineScope = MainScope()
) : ArtemisContextProvider {

    private val _courseId = MutableStateFlow<Long?>(null)

    override val stateFlow: StateFlow<ArtemisContext> = combine(
        serverConfigurationService.serverUrl,
        sessionGate.sessions,
        _courseId
    ) { serverUrl, session, courseId ->
        getArtemisContext(
            serverUrl = serverUrl,
            session = session,
            courseId = courseId
        )
    }.stateIn(scope, SharingStarted.Eagerly, ArtemisContextImpl.Empty)

    private fun getArtemisContext(
        serverUrl: String,
        session: SessionSnapshot?,
        courseId: Long?
    ): ArtemisContext {
        if (session == null) {
            return if (serverUrl.isEmpty()) {
                ArtemisContextImpl.Empty
            } else {
                ArtemisContextImpl.ServerSelected(serverUrl)
            }
        }

        if (courseId == null) {
            return ArtemisContextImpl.LoggedIn(
                serverUrl = session.token.serverUrl,
                authToken = session.authToken,
                loginName = session.token.loginName
            )
        }

        return ArtemisContextImpl.Course(
            serverUrl = session.token.serverUrl,
            authToken = session.authToken,
            loginName = session.token.loginName,
            courseId = courseId
        )
    }


    override fun setCourseId(courseId: Long) {
        Log.d(TAG, "Setting the courseId of the ArtemisContext to $courseId")
        _courseId.value = courseId
    }

    override fun clearCourseId() {
        Log.d(TAG, "Clearing the courseId of the ArtemisContext")
        _courseId.value = null
    }
}