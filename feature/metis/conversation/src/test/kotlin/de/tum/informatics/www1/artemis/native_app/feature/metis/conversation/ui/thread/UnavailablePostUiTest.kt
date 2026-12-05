package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.thread

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SpeakerNotesOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithText
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class UnavailablePostUiTest : BaseComposeTest() {

    @Test
    fun `retry button is hidden when retrying cannot help`() {
        composeTestRule.setContent {
            MaterialTheme {
                BasicDataStateUi<String>(
                    modifier = Modifier,
                    dataState = DataState.Failure(RuntimeException()),
                    failureText = "This message is no longer available.",
                    retryButtonText = "Try again",
                    failureImageVector = Icons.Outlined.SpeakerNotesOff,
                    showRetryButton = false,
                    enablePullToRefresh = false,
                    onClickRetry = {}
                ) { }
            }
        }

        composeTestRule.onNodeWithText("This message is no longer available.").assertExists()
        composeTestRule.onNodeWithText("Try again").assertDoesNotExist()
    }

    @Test
    fun `retry button is shown for other failures`() {
        composeTestRule.setContent {
            MaterialTheme {
                BasicDataStateUi<String>(
                    modifier = Modifier,
                    dataState = DataState.Failure(RuntimeException()),
                    failureText = "Something went wrong while loading the post.",
                    retryButtonText = "Try again",
                    enablePullToRefresh = false,
                    onClickRetry = {}
                ) { }
            }
        }

        composeTestRule.onNodeWithText("Something went wrong while loading the post.").assertExists()
        composeTestRule.onNodeWithText("Try again").assertExists()
    }
}
