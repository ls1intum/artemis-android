package de.tum.informatics.www1.artemis.native_app.feature.settings.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersion
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.ui.LinkOpener
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class SettingsAboutSectionTest {
    @get:Rule
    val compose = createComposeRule()

    private val openedLinks = mutableListOf<String>()

    @Test
    fun `the about section links to the server without showing its address`() {
        compose.setContent {
            SettingsScreen(
                accountDataState = DataState.Loading(),
                isLoggedIn = false,
                serverUrl = "https://artemis.example.org/",
                appVersion = AppVersion.UNKNOWN,
                linkOpener = object : LinkOpener {
                    override fun openLink(url: String) {
                        openedLinks += url
                    }
                },
                onRequestLogout = {},
                onRequestOpenAccountSettings = {},
                onRequestOpenNotificationSettings = {},
                isAiExperienceAvailable = false,
                onRequestOpenAiExperience = {},
                onDisplayThirdPartyLicenses = {}
            )
        }

        compose.onNodeWithText("artemis.example.org", substring = true).assertDoesNotExist()

        compose.onNodeWithText("Imprint").performScrollTo().performClick()
        assertEquals(listOf("https://artemis.example.org/imprint"), openedLinks)
    }
}
