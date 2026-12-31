package de.tum.informatics.www1.artemis.native_app.core.ui

import android.app.Activity
import android.content.Intent
import androidx.core.content.IntentCompat
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class ShareTextTest {

    // Every call site is a composable, so the context is an activity and no new task is needed.
    private val context: Activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    @Test
    fun `chooser wraps a plain text send with subject and chooser title`() {
        ShareText.share(context, "Sort (https://artemis.tum.de/courses/3/exercises/12)", "general")

        val chooser = shadowOf(context).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals(context.getString(R.string.share_text_chooser_title), chooser.getStringExtra(Intent.EXTRA_TITLE))
        assertNull(chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS))
        assertFalse(chooser.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)

        val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        assertEquals("Sort (https://artemis.tum.de/courses/3/exercises/12)", send.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("general", send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `no subject means no subject extra`() {
        ShareText.share(context, "text")

        val chooser = shadowOf(context).nextStartedActivity
        val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertFalse(send.hasExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `a title and a link are joined by a blank line`() {
        assertEquals(
            "Sort\n\nhttps://artemis.tum.de/courses/3/exercises/12",
            ShareText.titleWithLink("Sort", "https://artemis.tum.de/courses/3/exercises/12")
        )
    }

    @Test
    fun `a missing or blank title shares only the link`() {
        val webLink = "https://artemis.tum.de/courses/3"

        assertEquals(webLink, ShareText.titleWithLink(null, webLink))
        assertEquals(webLink, ShareText.titleWithLink(" ", webLink))
    }

    @Test
    fun `long text is shared in full`() {
        val text = "x".repeat(6000)
        ShareText.share(context, text)

        val chooser = shadowOf(context).nextStartedActivity
        val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(text, send.getStringExtra(Intent.EXTRA_TEXT))
    }
}
