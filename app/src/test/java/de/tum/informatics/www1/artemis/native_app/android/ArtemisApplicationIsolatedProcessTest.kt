package de.tum.informatics.www1.artemis.native_app.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.android.ui.NavigationBoundaryTestApplication
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowProcess
import org.robolectric.util.ReflectionHelpers

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class)
class ArtemisApplicationIsolatedProcessTest {

    @After
    fun tearDown() {
        ShadowProcess.reset()
        GlobalContext.stopKoin()
    }

    @Test
    fun `an isolated process starts nothing of the app`() {
        // The process of the pdf preview renders untrusted files and must not get the services or data of the app.
        ShadowProcess.setIsIsolated()
        // The application of the test environment started its own Koin.
        GlobalContext.stopKoin()

        val application = ArtemisApplication()
        // The system attaches the context before it creates the application.
        ReflectionHelpers.callInstanceMethod<Unit>(
            application,
            "attach",
            ReflectionHelpers.ClassParameter.from(Context::class.java, ApplicationProvider.getApplicationContext<Context>())
        )
        application.onCreate()

        assertNull(GlobalContext.getOrNull())
    }
}
