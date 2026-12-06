package de.tum.informatics.www1.artemis.native_app.core.ui

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class ExternalLinkLauncherTest {

    private val context: Application = ApplicationProvider.getApplicationContext()

    private fun nextStartedActivity(): Intent? = shadowOf(context).nextStartedActivity

    private fun hasNewTaskFlag(intent: Intent) = intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0

    @Test
    fun `https opens a view intent and adds the new task flag for a non activity context`() {
        assertTrue(ExternalLinkLauncher.open(context, Uri.parse("https://artemis.example/a")))

        val intent = nextStartedActivity()!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://artemis.example/a", intent.dataString)
        assertTrue(hasNewTaskFlag(intent))
    }

    @Test
    fun `upper case schemes are launched with a lower case scheme so that lower case intent filters match`() {
        shadowOf(context).checkActivities(true)
        val packageManager = shadowOf(context.packageManager)
        val browser = ComponentName("com.example.browser", "com.example.browser.BrowserActivity")
        packageManager.addActivityIfNotPresent(browser)
        packageManager.addIntentFilterForActivity(
            browser,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("http")
            }
        )
        val mailApp = ComponentName("com.example.mail", "com.example.mail.ComposeActivity")
        packageManager.addActivityIfNotPresent(mailApp)
        packageManager.addIntentFilterForActivity(
            mailApp,
            IntentFilter(Intent.ACTION_SENDTO).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("mailto")
            }
        )

        assertTrue(ExternalLinkLauncher.open(context, Uri.parse("HTTP://artemis.example/a")))
        assertEquals("http://artemis.example/a", nextStartedActivity()!!.dataString)

        assertTrue(ExternalLinkLauncher.open(context, Uri.parse("MAILTO:someone@example.com")))
        assertEquals("mailto:someone@example.com", nextStartedActivity()!!.dataString)
    }

    @Test
    fun `artemis links are restricted to this app and get the new task flag`() {
        assertTrue(ExternalLinkLauncher.open(context, Uri.parse("artemis://courses/1/exercises/2")))

        val intent = nextStartedActivity()!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(context.packageName, intent.`package`)
        assertEquals("artemis://courses/1/exercises/2", intent.dataString)
        assertTrue(hasNewTaskFlag(intent))
    }

    @Test
    fun `mailto links open a sendto intent and get the new task flag`() {
        assertTrue(ExternalLinkLauncher.open(context, Uri.parse("mailto:someone@example.com")))

        val intent = nextStartedActivity()!!
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("mailto:someone@example.com", intent.dataString)
        assertTrue(hasNewTaskFlag(intent))
    }

    @Test
    fun `an activity context does not get the new task flag`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

        assertTrue(ExternalLinkLauncher.open(activity, Uri.parse("https://artemis.example/a")))

        val intent = shadowOf(activity).nextStartedActivity!!
        assertFalse(hasNewTaskFlag(intent))
    }

    @Test
    fun `unsupported schemes are not launched`() {
        for (link in listOf(
            "foo:bar",
            "file:///sdcard/secret.pdf",
            "content://some.provider/file",
            "javascript:alert(1)",
            "intent://scan/#Intent;scheme=zxing;end",
            "www.example.com"
        )) {
            assertFalse(link, ExternalLinkLauncher.open(context, Uri.parse(link)))
            assertNull(link, nextStartedActivity())
        }
    }

    @Test
    fun `a link without a matching app is reported as not opened`() {
        shadowOf(context).checkActivities(true)

        assertFalse(ExternalLinkLauncher.open(context, Uri.parse("https://artemis.example/a")))
        assertFalse(ExternalLinkLauncher.open(context, Uri.parse("mailto:someone@example.com")))
        assertNull(nextStartedActivity())
    }

    @Test
    fun `a link with a matching app is opened while activity resolution is checked`() {
        shadowOf(context).checkActivities(true)
        val mailApp = ComponentName("com.example.mail", "com.example.mail.ComposeActivity")
        val packageManager = shadowOf(context.packageManager)
        packageManager.addActivityIfNotPresent(mailApp)
        packageManager.addIntentFilterForActivity(
            mailApp,
            IntentFilter(Intent.ACTION_SENDTO).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("mailto")
            }
        )

        assertTrue(ExternalLinkLauncher.open(context, Uri.parse("mailto:someone@example.com")))
        assertEquals(Intent.ACTION_SENDTO, nextStartedActivity()!!.action)
    }

    @Test
    fun `a refused launch is reported as not opened`() {
        val refusingContext = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent?) {
                throw SecurityException("refused")
            }

            override fun startActivity(intent: Intent?, options: Bundle?) {
                throw SecurityException("refused")
            }
        }

        for (link in listOf("https://artemis.example/a", "artemis://courses/1", "mailto:someone@example.com")) {
            assertFalse(link, ExternalLinkLauncher.open(refusingContext, Uri.parse(link)))
        }
    }

    @Test
    fun `the user is told when a link cannot be opened`() {
        ExternalLinkLauncher.showLinkCannotBeOpened(context)

        assertEquals(context.getString(R.string.link_cannot_be_opened), ShadowToast.getTextOfLatestToast())
    }
}
