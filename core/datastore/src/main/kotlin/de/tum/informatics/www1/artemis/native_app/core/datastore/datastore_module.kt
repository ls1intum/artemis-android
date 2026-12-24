package de.tum.informatics.www1.artemis.native_app.core.datastore

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionCredentialStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEnvironment
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournalStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRejectedListener
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRenewedListener
import de.tum.informatics.www1.artemis.native_app.core.datastore.impl.AccountServiceImpl
import de.tum.informatics.www1.artemis.native_app.core.datastore.impl.ArtemisContextProviderImpl
import de.tum.informatics.www1.artemis.native_app.core.datastore.impl.DataStoreSessionJournalStore
import de.tum.informatics.www1.artemis.native_app.core.datastore.impl.JwtCredentialStore
import de.tum.informatics.www1.artemis.native_app.core.datastore.impl.ServerConfigurationServiceImpl
import de.tum.informatics.www1.artemis.native_app.core.datastore.impl.ServerProfileInfoServiceImpl
import kotlinx.coroutines.flow.first
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.binds
import org.koin.dsl.module

val datastoreModule = module {
    single<SessionJournalStore> { DataStoreSessionJournalStore(androidContext()) }
    single<SessionCredentialStore> { JwtCredentialStore(androidContext()) }
    single<SessionEnvironment> {
        // Resolved on use: the cleanups depend on services that depend on the gate.
        val koin = getKoin()
        object : SessionEnvironment {
            override suspend fun currentServerUrl(): String =
                koin.get<ServerConfigurationService>().serverUrl.first()

            override fun cleanups(): List<SessionEndCleanup> = koin.getAll()

            override fun restoreHooks(): List<SessionRestoreHook> = koin.getAll()
        }
    }
    single { SessionGate(get(), get(), get()) }

    single { AccountServiceImpl(get(), get()) } binds arrayOf(
        AccountService::class,
        SessionRejectedListener::class,
        SessionRenewedListener::class
    )
    single<ServerConfigurationService> { ServerConfigurationServiceImpl(androidContext(), get()) }
    single<ArtemisContextProvider> { ArtemisContextProviderImpl(get(), get()) }
    single<ServerProfileInfoService> { ServerProfileInfoServiceImpl(get()) }
}
