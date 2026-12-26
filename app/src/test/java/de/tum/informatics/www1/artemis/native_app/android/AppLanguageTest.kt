package de.tum.informatics.www1.artemis.native_app.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.android.ui.NavigationBoundaryTestApplication
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class, qualifiers = "de")
@Category(UnitTest::class)
class AppLanguageTest {
    @After
    fun stopTestServices() {
        stopKoin()
    }

    @Test
    fun `the app is English on a German device`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertEquals("Unknown user", context.getString(R.string.conversation_unknown_user))
    }
}
