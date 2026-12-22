package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work

import android.content.Context
import android.content.Intent
import android.net.Uri
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.BaseCreatePostWorker.PostType
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class SendFailureContentIntentTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `failed post opens the conversation in the main activity`() {
        val savedIntent = buildSavedIntent(type = PostType.POST, parentPostId = null)

        assertMainActivityViewIntent(savedIntent)
        assertEquals(
            Uri.parse("artemis://courses/1/communication?conversationId=2"),
            savedIntent.data
        )
    }

    @Test
    fun `failed answer post opens the thread in the main activity`() {
        val savedIntent = buildSavedIntent(type = PostType.ANSWER_POST, parentPostId = 3L)

        assertMainActivityViewIntent(savedIntent)
        assertEquals(Uri.parse("artemis://courses/1/2/3"), savedIntent.data)
    }

    private fun buildSavedIntent(type: PostType, parentPostId: Long?): Intent {
        val pendingIntent = buildSendFailureContentIntent(
            context = context,
            requestCode = 42,
            type = type,
            courseId = 1L,
            conversationId = 2L,
            parentPostId = parentPostId
        )

        val shadow = shadowOf(pendingIntent)
        assertEquals(42, shadow.requestCode)
        return shadow.savedIntent
    }

    private fun assertMainActivityViewIntent(intent: Intent) {
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(context.packageName, intent.component?.packageName)
        assertEquals(
            "de.tum.informatics.www1.artemis.native_app.android.ui.MainActivity",
            intent.component?.className
        )
    }
}
