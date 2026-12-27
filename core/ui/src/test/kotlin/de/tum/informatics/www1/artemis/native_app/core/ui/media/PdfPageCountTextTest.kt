package de.tum.informatics.www1.artemis.native_app.core.ui.media

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PdfPageCountTextTest {
    @Test
    fun `the page counter reads as a sentence`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertEquals("Page 1 of 12", context.getString(R.string.pdf_view_page_count, 1, 12))
    }
}
