package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.BuildConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * Covers [AuthCookieUtil.shouldAttachAuthCookie]. Pure JVM; `BuildConfig`
 * is resolved from the module's generated class on the test classpath.
 */
@Category(UnitTest::class)
class AuthCookieUtilTest {

    private val artemis = "https://artemis.tum.de"
    private val token = "signed.jwt.value"

    @Test
    fun `same origin with explicit port attaches cookie`() {
        assertTrue(
            AuthCookieUtil.shouldAttachAuthCookie(
                "https://artemis.tum.de:443/api/foo",
                artemis,
                token,
            )
        )
    }

    @Test
    fun `same host different scheme rejects cookie`() {
        // http on routable host is unsafe regardless of debug flag
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "http://artemis.tum.de",
                artemis,
                token,
            )
        )
    }

    @Test
    fun `same host different port rejects cookie`() {
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "https://artemis.tum.de:8443",
                artemis,
                token,
            )
        )
    }

    @Test
    fun `subdomain rejects cookie`() {
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "https://attacker.artemis.tum.de",
                artemis,
                token,
            )
        )
    }

    @Test
    fun `superdomain rejects cookie`() {
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "https://tum.de",
                artemis,
                token,
            )
        )
    }

    @Test
    fun `unrelated host rejects cookie - the live PoC case`() {
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "http://10.0.2.2:8099/x.png",
                "https://artemis-test3.artemis.cit.tum.de",
                token,
            )
        )
    }

    @Test
    fun `default port omission vs explicit`() {
        assertTrue(
            AuthCookieUtil.shouldAttachAuthCookie(
                "https://artemis.tum.de",
                "https://artemis.tum.de:443",
                token,
            )
        )
    }

    @Test
    fun `trailing slash on server url is fine`() {
        assertTrue(
            AuthCookieUtil.shouldAttachAuthCookie(
                "https://artemis.tum.de/api/x",
                "https://artemis.tum.de/",
                token,
            )
        )
    }

    @Test
    fun `host case is ignored`() {
        assertTrue(
            AuthCookieUtil.shouldAttachAuthCookie(
                "https://ARTEMIS.TUM.DE/api/x",
                artemis,
                token,
            )
        )
    }

    @Test
    fun `userinfo on target cannot bypass host check`() {
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "https://user:pass@attacker.example/",
                artemis,
                token,
            )
        )
    }

    @Test
    fun `file scheme target is rejected`() {
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "file:///etc/passwd",
                artemis,
                token,
            )
        )
    }

    @Test
    fun `javascript scheme target is rejected`() {
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "javascript:alert(1)",
                artemis,
                token,
            )
        )
    }

    @Test
    fun `data scheme target is rejected`() {
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "data:text/plain;base64,aGk=",
                artemis,
                token,
            )
        )
    }

    @Test
    fun `blank target url is rejected`() {
        assertFalse(AuthCookieUtil.shouldAttachAuthCookie("", artemis, token))
    }

    @Test
    fun `blank server url is rejected`() {
        assertFalse(AuthCookieUtil.shouldAttachAuthCookie("https://artemis.tum.de", "", token))
    }

    @Test
    fun `unparseable target url is rejected`() {
        assertFalse(AuthCookieUtil.shouldAttachAuthCookie("not a url", artemis, token))
    }

    @Test
    fun `unparseable server url is rejected`() {
        assertFalse(AuthCookieUtil.shouldAttachAuthCookie("https://artemis.tum.de", "not a url", token))
    }

    @Test
    fun `blank token is rejected`() {
        assertFalse(AuthCookieUtil.shouldAttachAuthCookie("https://artemis.tum.de", artemis, ""))
    }

    @Test
    fun `whitespace token is rejected`() {
        assertFalse(AuthCookieUtil.shouldAttachAuthCookie("https://artemis.tum.de", artemis, "   "))
    }

    @Test
    fun `null token is rejected`() {
        assertFalse(AuthCookieUtil.shouldAttachAuthCookie("https://artemis.tum.de", artemis, null))
    }

    @Test
    fun `http on loopback accepted in debug build`() {
        // The loopback carve-out only exists in debug builds, so this test
        // is meaningful only there. In release the policy correctly refuses
        // plain http, so we skip the assertion rather than invert it.
        assumeTrue(BuildConfig.DEBUG)
        assertTrue(
            AuthCookieUtil.shouldAttachAuthCookie(
                "http://localhost:8080/api",
                "http://localhost:8080",
                token,
            )
        )
    }

    @Test
    fun `http on emulator loopback accepted in debug build`() {
        assumeTrue(BuildConfig.DEBUG)
        assertTrue(
            AuthCookieUtil.shouldAttachAuthCookie(
                "http://10.0.2.2:8080/api",
                "http://10.0.2.2:8080",
                token,
            )
        )
    }

    @Test
    fun `http on loopback rejected in release build`() {
        assumeTrue(!BuildConfig.DEBUG)
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "http://localhost:8080/api",
                "http://localhost:8080",
                token,
            )
        )
    }

    @Test
    fun `loopback alias mismatch is rejected`() {
        assertFalse(
            AuthCookieUtil.shouldAttachAuthCookie(
                "http://localhost:8080",
                "http://127.0.0.1:8080",
                token,
            )
        )
    }
}
