package de.tum.informatics.www1.artemis.native_app.core.model.account

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@Category(UnitTest::class)
class AccountAiSelectionTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    private fun account(selection: String): Account =
        json.decodeFromString("""{"login": "alice", "selectedLLMUsage": "$selection"}""")

    @Test
    fun `every decision of the server is read`() {
        assertEquals(AiSelectionDecision.CloudAi, account("CLOUD_AI").selectedLLMUsage)
        assertEquals(AiSelectionDecision.LocalAi, account("LOCAL_AI").selectedLLMUsage)
        assertEquals(AiSelectionDecision.NoAi, account("NO_AI").selectedLLMUsage)
    }

    @Test
    fun `the time of the decision is read`() {
        val account: Account = json.decodeFromString(
            """{"selectedLLMUsage": "NO_AI", "selectedLLMUsageTimestamp": "2026-12-01T10:00:00Z"}"""
        )

        assertEquals(Instant.parse("2026-12-01T10:00:00Z"), account.selectedLLMUsageTimestamp)
    }

    @Test
    fun `an unknown decision counts as not decided and keeps the account readable`() {
        val account = account("SOMETHING_NEW")

        assertNull(account.selectedLLMUsage)
        assertEquals("alice", account.username)
    }

    @Test
    fun `an account without a decision stays readable`() {
        assertNull(json.decodeFromString<Account>("""{"login": "alice"}""").selectedLLMUsage)
    }

    @Test
    fun `only cloud and local AI count as enabled`() {
        assertTrue(AiSelectionDecision.CloudAi.isAiEnabled)
        assertTrue(AiSelectionDecision.LocalAi.isAiEnabled)
        assertFalse(AiSelectionDecision.NoAi.isAiEnabled)
    }

    @Test
    fun `Iris is available only if the server lists its module`() {
        assertTrue(ProfileInfo(activeModuleFeatures = listOf("passkey", "iris")).isIrisEnabled)
        assertFalse(ProfileInfo(activeModuleFeatures = listOf("passkey")).isIrisEnabled)
    }
}
