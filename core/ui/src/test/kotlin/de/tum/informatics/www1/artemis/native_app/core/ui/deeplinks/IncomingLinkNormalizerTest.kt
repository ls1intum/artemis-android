package de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks

import android.net.Uri
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class IncomingLinkNormalizerTest {

    @Test
    fun `bare messages link is rewritten to the course communication link`() {
        assertNormalized("artemis://courses/3/communication", "artemis://courses/3/messages")
        assertNormalized("artemis://courses/3/communication", "artemis://courses/3/messages/")
    }

    @Test
    fun `links with arguments are unchanged`() {
        assertUnchanged("artemis://courses/3/messages?conversationId=275")
        assertUnchanged("artemis://courses/3/messages?username=ga96yen")
    }

    @Test
    fun `other links are unchanged`() {
        assertUnchanged("artemis://courses/3")
        assertUnchanged("artemis://courses/3/11/51")
        assertUnchanged("https://artemis.tum.de/courses/3/messages")
        assertUnchanged("de.tum.cit.ase.artemis://oauth2callback?code=1")
    }

    @Test
    fun `missing link stays missing`() {
        assertNull(IncomingLinkNormalizer.normalize(null))
    }

    private fun assertNormalized(expected: String, input: String) {
        assertEquals(Uri.parse(expected), IncomingLinkNormalizer.normalize(Uri.parse(input)))
    }

    private fun assertUnchanged(input: String) {
        assertNormalized(input, input)
    }
}
