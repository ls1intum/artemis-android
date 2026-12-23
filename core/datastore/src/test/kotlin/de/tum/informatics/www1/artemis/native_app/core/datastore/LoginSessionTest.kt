package de.tum.informatics.www1.artemis.native_app.core.datastore

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class LoginSessionTest {

    @Test
    fun `the session of a token is the hex sha-256 of the token`() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", LoginSession.of("abc"))
    }

    @Test
    fun `another token is another session`() {
        assertNotEquals(LoginSession.of("token"), LoginSession.of("token2"))
        assertEquals(LoginSession.of("token"), LoginSession.of("token"))
    }
}
