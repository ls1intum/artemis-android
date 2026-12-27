package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The actions of a message have the same names as in the iOS app. */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PostActionNamesTest {
    @Test
    fun `the actions of a message are named as on iOS`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val names = listOf(
            R.string.post_reply,
            R.string.post_forward,
            R.string.post_save,
            R.string.post_unsave,
            R.string.post_copy_text,
            R.string.post_pin,
            R.string.post_unpin,
            R.string.post_edit,
            R.string.post_delete
        ).map(context::getString)

        assertEquals(
            listOf(
                "Reply",
                "Forward",
                "Save",
                "Remove",
                "Copy Text",
                "Pin Message",
                "Unpin Message",
                "Edit Message",
                "Delete Message"
            ),
            names
        )
    }
}
