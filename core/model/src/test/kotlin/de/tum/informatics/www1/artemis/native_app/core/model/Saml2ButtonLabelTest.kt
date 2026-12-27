package de.tum.informatics.www1.artemis.native_app.core.model

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.Saml2Config
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class Saml2ButtonLabelTest {

    // Servers send the key the way it is written in their configuration file.
    @Test
    fun `the button label is read in both spellings`() {
        assertEquals("IdP Login", Json.decodeFromString<Saml2Config>("""{"buttonLabel":"IdP Login"}""").buttonLabel)
        assertEquals("IdP Login", Json.decodeFromString<Saml2Config>("""{"button-label":"IdP Login"}""").buttonLabel)
    }
}
