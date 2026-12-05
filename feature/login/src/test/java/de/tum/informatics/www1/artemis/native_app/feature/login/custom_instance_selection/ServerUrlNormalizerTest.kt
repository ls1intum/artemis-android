package de.tum.informatics.www1.artemis.native_app.feature.login.custom_instance_selection

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals

@Category(UnitTest::class)
class ServerUrlNormalizerTest {

    @Test
    fun `blank input is blank`() {
        assertEquals(NormalizedServerUrl.Blank, ServerUrlNormalizer.normalize(""))
        assertEquals(NormalizedServerUrl.Blank, ServerUrlNormalizer.normalize("   "))
    }

    @Test
    fun `input without scheme gets https`() {
        assertValid("https://artemis.example.org", "artemis.example.org")
        assertValid("https://artemis.example.org", "  artemis.example.org  ")
    }

    @Test
    fun `host with port and without scheme gets https`() {
        assertValid("https://artemis.example.org:8443", "artemis.example.org:8443")
        assertValid("https://localhost:8080", "localhost:8080")
    }

    @Test
    fun `trailing slash and path are kept`() {
        assertValid("https://artemis.example.org/", "artemis.example.org/")
        assertValid("https://artemis.example.org/artemis", "artemis.example.org/artemis")
    }

    @Test
    fun `explicit http and https are kept`() {
        assertValid("https://artemis.example.org", "https://artemis.example.org")
        assertValid("http://artemis.example.org", "http://artemis.example.org")
    }

    @Test
    fun `scheme is lowercased`() {
        assertValid("https://artemis.example.org", "HTTPS://artemis.example.org")
        assertValid("http://artemis.example.org", "Http://artemis.example.org")
    }

    @Test
    fun `protocol relative input gets https`() {
        assertValid("https://artemis.example.org", "//artemis.example.org")
    }

    @Test
    fun `unsupported schemes are invalid`() {
        assertInvalid("ftp://artemis.example.org")
        assertInvalid("file:///etc/hosts")
        assertInvalid("mailto:admin@example.org")
        assertInvalid("javascript:alert(1)")
        assertInvalid("mailto:123@example.org")
    }

    @Test
    fun `internationalized host names are valid`() {
        assertValid("https://bücher.example", "https://bücher.example")
        assertValid("https://bücher.example", "bücher.example")
    }

    @Test
    fun `input without host is invalid`() {
        assertInvalid("https://")
        assertInvalid("//")
        assertInvalid("https:///path")
    }

    @Test
    fun `malformed input is invalid`() {
        assertInvalid("artemis example org")
    }

    private fun assertValid(expected: String, input: String) {
        assertEquals(NormalizedServerUrl.Valid(expected), ServerUrlNormalizer.normalize(input))
    }

    private fun assertInvalid(input: String) {
        assertEquals(NormalizedServerUrl.Invalid, ServerUrlNormalizer.normalize(input))
    }
}
