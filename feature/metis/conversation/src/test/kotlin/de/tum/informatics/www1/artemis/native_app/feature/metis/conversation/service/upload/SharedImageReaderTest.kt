package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals

@Category(UnitTest::class)
class SharedImageReaderTest {

    @Test
    fun `a file name keeps nothing with a meaning in markdown or a header`() {
        val names = mapOf(
            "photo_1-a.png" to "photo_1-a.jpg",
            "Holiday photo.jpeg" to "Holiday-photo.jpg",
            "photo" to "photo.jpg",
            "a](https://evil.example) ![b.png" to "a-https-evil-example-b.jpg",
            "a\r\nX-Header: 1.png" to "a-X-Header-1.jpg",
            "../../secret.png" to "secret.jpg",
            "Über.png" to "ber.jpg",
            "\uD83D\uDE00.png" to "image.jpg",
            ".png" to "image.jpg",
            "" to "image.jpg",
            "a".repeat(100) to "a".repeat(64) + ".jpg"
        )

        names.forEach { (name, expected) -> assertEquals(expected, SharedImageReader.safeFileName(name, "jpg")) }
    }

    @Test
    fun `a file without a usable name is named after its type`() {
        assertEquals("image.png", SharedImageReader.safeFileName("", "png"))
        assertEquals("image.gif", SharedImageReader.safeFileName(".gif", "gif"))
        assertEquals("file.pdf", SharedImageReader.safeFileName("", "pdf"))
        assertEquals("file.pdf", SharedImageReader.safeFileName("\uD83D\uDE00.pdf", "pdf"))
        assertEquals("Report.pdf", SharedImageReader.safeFileName("Report.png", "pdf"))
    }
}
