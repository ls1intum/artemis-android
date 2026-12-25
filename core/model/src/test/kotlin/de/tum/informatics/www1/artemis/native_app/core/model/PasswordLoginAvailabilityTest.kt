package de.tum.informatics.www1.artemis.native_app.core.model

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class PasswordLoginAvailabilityTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Test
    fun `a server without saml2 offers the password login`() {
        assertFalse(profileInfo("""{}""").isPasswordLoginDisabled)
    }

    @Test
    fun `a saml2 server that sends no new passwords offers the password login`() {
        // Artemis 9.9: enablePassword only decides whether new saml2 users are sent a link to set a password.
        val profileInfo = profileInfo(
            """{"saml2":{"buttonLabel":"IdP Login","enablePassword":false,"passwordLoginDisabled":false}}"""
        )

        assertFalse(profileInfo.isPasswordLoginDisabled)
    }

    @Test
    fun `a saml2 server without password settings offers the password login`() {
        // Artemis 10 no longer sends either setting.
        assertFalse(profileInfo("""{"saml2":{"buttonLabel":"IdP Login"}}""").isPasswordLoginDisabled)
    }

    @Test
    fun `a saml2 server can disable the password login`() {
        val profileInfo = profileInfo("""{"saml2":{"enablePassword":true,"passwordLoginDisabled":true}}""")

        assertTrue(profileInfo.isPasswordLoginDisabled)
    }

    private fun profileInfo(payload: String): ProfileInfo = json.decodeFromString(payload)
}
