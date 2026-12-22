package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.list

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.CourseNotificationSheetContent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val TEST_TAG_LIST = "TEST_TAG_LIST"
private const val TEST_TAG_OPEN_SETTINGS = "TEST_TAG_OPEN_SETTINGS"
private const val TEST_TAG_SETTINGS = "TEST_TAG_SETTINGS"
private const val TEST_TAG_LEAVE_SETTINGS = "TEST_TAG_LEAVE_SETTINGS"

/**
 * The settings open inside the sheet, like in the navigation stack of the iOS sheet.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationSheetContentTest : BaseComposeTest() {

    private var closed = 0
    private var listState: LazyListState? = null

    private var backDispatcher: OnBackPressedDispatcher? = null

    private fun setContent() {
        composeTestRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            CourseNotificationSheetContent(
                modifier = Modifier,
                courseId = CourseNotificationFixtures.COURSE_ID,
                onClose = { closed++ },
                onOpenDeeplink = {},
                settingsContent = { onNavigateBack ->
                    Button(
                        modifier = Modifier.testTag(TEST_TAG_LEAVE_SETTINGS),
                        onClick = onNavigateBack
                    ) {
                        Text("Settings", modifier = Modifier.testTag(TEST_TAG_SETTINGS))
                    }
                },
                listContent = { onOpenSettings ->
                    val state = rememberLazyListState()
                    listState = state
                    Column {
                        Button(
                            modifier = Modifier.testTag(TEST_TAG_OPEN_SETTINGS),
                            onClick = onOpenSettings
                        ) {
                            Text("Open settings")
                        }
                        LazyColumn(
                            modifier = Modifier
                                .height(200.dp)
                                .testTag(TEST_TAG_LIST),
                            state = state
                        ) {
                            items(50) { index -> Text("Row $index", modifier = Modifier.height(40.dp)) }
                        }
                    }
                }
            )
        }
    }

    private fun pressBack() {
        composeTestRule.runOnIdle { checkNotNull(backDispatcher).onBackPressed() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `back leaves the settings first and then closes the sheet`() {
        setContent()

        composeTestRule.onNodeWithTag(TEST_TAG_OPEN_SETTINGS).performClick()
        composeTestRule.onNodeWithTag(TEST_TAG_SETTINGS, useUnmergedTree = true).assertExists()

        pressBack()
        composeTestRule.onNodeWithTag(TEST_TAG_LIST).assertExists()
        assertEquals(0, closed)

        pressBack()
        assertEquals(1, closed)
    }

    @Test
    fun `the list keeps its scroll position while the settings are shown`() {
        setContent()

        composeTestRule.onNodeWithTag(TEST_TAG_LIST).performScrollToIndex(30)
        val scrolledTo = composeTestRule.runOnIdle { checkNotNull(listState).firstVisibleItemIndex }

        composeTestRule.onNodeWithTag(TEST_TAG_OPEN_SETTINGS).performClick()
        composeTestRule.onNodeWithTag(TEST_TAG_LEAVE_SETTINGS).performClick()

        assertEquals(30, scrolledTo)
        composeTestRule.runOnIdle { assertEquals(scrolledTo, listState?.firstVisibleItemIndex) }
    }
}
