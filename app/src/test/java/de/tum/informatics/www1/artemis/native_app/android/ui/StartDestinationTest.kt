package de.tum.informatics.www1.artemis.native_app.android.ui

import android.net.Uri
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.DashboardScreenRoute
import de.tum.informatics.www1.artemis.native_app.feature.login.LoginScreenRoute
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class)
@Category(UnitTest::class)
class StartDestinationTest {
    private val link = Uri.parse("artemis://courses/3/communication")

    @After
    fun stopTestServices() {
        org.koin.core.context.stopKoin()
    }

    @Test
    fun `an unfinished notification setup is shown again and opens the link afterwards`() {
        assertEquals(
            LoginScreenRoute(nextDestination = link.toString(), isNotificationSetupPending = true),
            startDestinationOf(isLoggedIn = true, isNotificationSetupPending = true, link = link)
        )
    }

    @Test
    fun `the dashboard is shown after a finished setup and the login without a session`() {
        assertEquals(
            DashboardScreenRoute,
            startDestinationOf(isLoggedIn = true, isNotificationSetupPending = false, link = link)
        )
        assertEquals(
            LoginScreenRoute(null),
            startDestinationOf(isLoggedIn = false, isNotificationSetupPending = false, link = link)
        )
    }
}
