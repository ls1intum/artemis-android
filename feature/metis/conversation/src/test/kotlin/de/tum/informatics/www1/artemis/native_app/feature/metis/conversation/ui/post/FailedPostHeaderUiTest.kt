package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.account.User
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.CreatePostStatus
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.post.PostItemMainContent
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FailedPostHeaderUiTest : BaseComposeTest() {

    private val authorName = "Markus"

    @Test
    fun `failed post shows the failure label below the fully displayed author name`() {
        val post = StandalonePost(
            id = null,
            author = User(id = 1L, name = authorName),
            content = "Hello"
        )

        composeTestRule.setContent {
            MaterialTheme {
                // Posts are shown in a lazy list, which gives them an unbounded height.
                LazyColumn(modifier = Modifier.width(240.dp)) {
                    item {
                        PostItemMainContent(
                            post = post,
                            postStatus = CreatePostStatus.FAILED,
                            onClick = {},
                            onLongClick = {}
                        )
                    }
                }
            }
        }

        val failureLabel = composeTestRule.onNodeWithText(context.getString(R.string.post_sending_failed))
        val authorNameNode = composeTestRule.onNodeWithText(authorName)

        failureLabel.assertIsDisplayed()
        authorNameNode.assertIsDisplayed()

        val labelBounds = failureLabel.getUnclippedBoundsInRoot()
        val authorNameBounds = authorNameNode.getUnclippedBoundsInRoot()
        assertTrue(labelBounds.top >= authorNameBounds.bottom)

        val textLayoutResults = mutableListOf<TextLayoutResult>()
        authorNameNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(textLayoutResults) }
        val authorNameLayout = textLayoutResults.single()
        // The name is not cut off when its laid out width covers the width the whole name needs.
        assertTrue(authorNameLayout.multiParagraph.intrinsics.maxIntrinsicWidth <= authorNameLayout.size.width)
    }
}
