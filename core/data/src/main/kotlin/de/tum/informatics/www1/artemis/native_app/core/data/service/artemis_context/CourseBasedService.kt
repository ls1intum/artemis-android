package de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged

interface CourseBasedService: ArtemisContextBasedService<ArtemisContext.Course>

abstract class CourseBasedServiceImpl(
    ktorProvider: KtorProvider,
    artemisContextProvider: ArtemisContextProvider,
) : ArtemisContextBasedServiceImpl<ArtemisContext.Course>(
    ktorProvider,
    artemisContextProvider,
    ArtemisContext.Course::class
) {
    suspend fun courseId(): Long = artemisContext().courseId

    override val onArtemisContextChanged: Flow<ArtemisContext.Course> = filteredArtemisContextFlow
        .distinctUntilChanged { old, new ->
            // Consider contexts equal if they belong to the same login, regardless of type and token. The server renews
            // the token of a login in use. Every request reads the current one, so there is no need to load anything again.
            old.serverUrl == new.serverUrl
                    && old.loginName == new.loginName
                    && old.courseId == new.courseId
        }
}