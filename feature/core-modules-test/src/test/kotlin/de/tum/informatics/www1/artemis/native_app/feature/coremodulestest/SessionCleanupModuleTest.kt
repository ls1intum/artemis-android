package de.tum.informatics.www1.artemis.native_app.feature.coremodulestest

import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.android.appModule
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEnvironment
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRejectedListener
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRenewedListener
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * Every cleanup of an ended session is bound in the app's graph, so the session gate runs all of them.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class SessionCleanupModuleTest {

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `the app graph resolves all session cleanups in order`() {
        val koin = startKoin {
            androidContext(ApplicationProvider.getApplicationContext())
            modules(appModule)
        }.koin

        val environment = koin.get<SessionEnvironment>()

        assertEquals(
            listOf("push", "metis", "account_data_cache", "calendar_widget"),
            environment.cleanups().sortedBy { it.order }.map { it.id }
        )
        assertEquals(environment.cleanups().toSet(), koin.getAll<SessionEndCleanup>().toSet())
        assertEquals(1, environment.restoreHooks().size)
        assertEquals(environment.restoreHooks().toSet(), koin.getAll<SessionRestoreHook>().toSet())
        // The gate resolves without a dependency cycle.
        koin.get<SessionGate>()
        // The HTTP client reports rejected and renewed credentials to the account service.
        assertSame<Any>(koin.get<AccountService>(), koin.get<SessionRejectedListener>())
        assertSame<Any>(koin.get<AccountService>(), koin.get<SessionRenewedListener>())
    }
}
