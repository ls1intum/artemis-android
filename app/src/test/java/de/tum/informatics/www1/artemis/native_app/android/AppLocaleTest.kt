package de.tum.informatics.www1.artemis.native_app.android

import android.app.Application
import android.app.Instrumentation
import android.icu.text.RelativeDateTimeFormatter
import de.tum.informatics.www1.artemis.native_app.android.ui.NavigationBoundaryTestApplication
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.text.DateFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class, qualifiers = "de-rDE")
@Category(UnitTest::class)
class AppLocaleTest {
    // 5 March 2027, 12:00 UTC
    private val date = Date(1_804_248_000_000)

    private val deviceLocale = Locale.getDefault()
    private lateinit var application: Application

    @Before
    fun startApplication() {
        application = Instrumentation.newApplication(
            ArtemisApplication::class.java,
            RuntimeEnvironment.getApplication()
        )
    }

    @After
    fun stopServices() {
        Locale.setDefault(deviceLocale)
        stopKoin()
    }

    @Test
    fun `dates and relative times are English on a German device`() {
        assertEquals("in 3 days", inThreeDays())
        assertEquals("05 March 2027", SimpleDateFormat("dd MMMM yyyy", Locale.getDefault()).format(date))
        assertEquals("5 March 2027", DateFormat.getDateInstance(DateFormat.LONG).format(date))
    }

    @Test
    fun `the region of the device decides about the format`() {
        assertEquals(Locale("en", "DE"), Locale.getDefault())
        assertEquals("1,5", NumberFormat.getNumberInstance().format(1.5))
    }

    @Test
    fun `dates stay English when the settings of the device change`() {
        RuntimeEnvironment.setQualifiers("de-rAT")
        assertEquals(Locale("de", "AT"), Locale.getDefault())
        application.onConfigurationChanged(application.resources.configuration)

        assertEquals(Locale("en", "AT"), Locale.getDefault())
        assertEquals("in 3 days", inThreeDays())
    }

    @Test
    @Config(qualifiers = "en-rGB")
    fun `an English device keeps its locale`() {
        assertEquals(Locale.UK, Locale.getDefault())
    }

    private fun inThreeDays(): String = RelativeDateTimeFormatter.getInstance().format(
        3.0,
        RelativeDateTimeFormatter.Direction.NEXT,
        RelativeDateTimeFormatter.RelativeUnit.DAYS
    )
}
