package de.tum.informatics.www1.artemis.native_app.feature.exercise_view.viewresult

import android.graphics.Bitmap
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult.REVIEW_IMAGE_MAX_EDGE
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult.decodeBoundedBitmap
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult.reviewImageSampleSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(UnitTest::class)
class ReviewImageDecodingTest {
    @Test fun `sample size halves until the longest edge fits`() {
        assertEquals(1, reviewImageSampleSize(800, 600))
        assertEquals(1, reviewImageSampleSize(2048, 100))
        assertEquals(2, reviewImageSampleSize(2049, 100))
        assertEquals(2, reviewImageSampleSize(3000, 4000))
        assertEquals(8, reviewImageSampleSize(12000, 9000))
        assertEquals(1, reviewImageSampleSize(0, 0))
    }

    @Test fun `a huge photo is decoded downsampled and an unreadable file yields no bitmap`() {
        val file = File.createTempFile("review-large", ".png")
        try {
            Bitmap.createBitmap(4200, 60, Bitmap.Config.ARGB_8888).also { source ->
                file.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            val decoded = decodeBoundedBitmap(file.path)
            assertNotNull(decoded)
            assertTrue(maxOf(decoded!!.width, decoded.height) <= REVIEW_IMAGE_MAX_EDGE)
            file.writeText("not an image")
            assertNull(decodeBoundedBitmap(file.path))
        } finally { file.delete() }
    }
}
