package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.list

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.CourseNotificationModalSheet
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.CourseNotificationSheetContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val TEST_TAG_OPEN_TARGET = "TEST_TAG_OPEN_TARGET"
private const val TEST_TAG_OPEN_SETTINGS = "TEST_TAG_OPEN_SETTINGS"
private const val TEST_TAG_SETTINGS = "TEST_TAG_SETTINGS"
private const val TEST_TAG_LIST = "TEST_TAG_LIST"

/**
 * The production modal sheet: one target per opening, ViewModels that live as long as the sheet, and Back in the
 * sheet's own window.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationModalSheetTest : BaseComposeTest() {

    class RecordingViewModel : ViewModel() {
        var cleared = false

        override fun onCleared() {
            cleared = true
        }
    }

    private var isShown by mutableStateOf(true)
    private var dismissed = 0
    private val openedTargets = mutableListOf<String>()
    private val viewModels = mutableListOf<RecordingViewModel>()
    private var sheetBackDispatcher: OnBackPressedDispatcher? = null

    private fun setSheet() {
        composeTestRule.setContent {
            if (isShown) {
                CourseNotificationModalSheet(
                    onDismissRequest = {
                        dismissed++
                        isShown = false
                    },
                    onOpenDeeplink = { openedTargets += it }
                ) { onClose, onOpenDeeplink ->
                    val viewModel: RecordingViewModel = viewModel()
                    if (viewModels.lastOrNull() !== viewModel) viewModels += viewModel
                    sheetBackDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

                    CourseNotificationSheetContent(
                        modifier = Modifier,
                        courseId = CourseNotificationFixtures.COURSE_ID,
                        onClose = onClose,
                        onOpenDeeplink = onOpenDeeplink,
                        settingsContent = { Text("Settings", modifier = Modifier.testTag(TEST_TAG_SETTINGS)) },
                        listContent = { onOpenSettings ->
                            Column {
                                Button(
                                    modifier = Modifier.testTag(TEST_TAG_OPEN_TARGET),
                                    onClick = { onOpenDeeplink("artemis://target") }
                                ) {
                                    Text("Open")
                                }
                                Button(
                                    modifier = Modifier.testTag(TEST_TAG_OPEN_SETTINGS),
                                    onClick = onOpenSettings
                                ) {
                                    Text("Settings", modifier = Modifier.testTag(TEST_TAG_LIST))
                                }
                            }
                        }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `a target is opened once even when tapped again while the sheet closes`() {
        // Keeps the sheet shown, so the second tap reaches the same sheet.
        composeTestRule.setContent {
            CourseNotificationModalSheet(
                onDismissRequest = { dismissed++ },
                onOpenDeeplink = { openedTargets += it }
            ) { _, onOpenDeeplink ->
                Button(
                    modifier = Modifier.testTag(TEST_TAG_OPEN_TARGET),
                    onClick = { onOpenDeeplink("artemis://target") }
                ) {
                    Text("Open")
                }
            }
        }

        composeTestRule.onNodeWithTag(TEST_TAG_OPEN_TARGET).performClick()
        composeTestRule.onNodeWithTag(TEST_TAG_OPEN_TARGET).performClick()

        assertEquals(listOf("artemis://target"), openedTargets)
        assertEquals(1, dismissed)
    }

    @Test
    fun `closing the sheet clears its ViewModels and opening it again creates new ones`() {
        setSheet()
        val first = viewModels.single()

        composeTestRule.onNodeWithTag(TEST_TAG_OPEN_TARGET).performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("artemis://target"), openedTargets)
        assertTrue(first.cleared)

        isShown = true
        composeTestRule.waitForIdle()

        assertEquals(2, viewModels.size)
        assertNotSame(first, viewModels.last())
    }

    @Test
    fun `back in the sheet window leaves the settings first and then closes the sheet`() {
        setSheet()

        composeTestRule.onNodeWithTag(TEST_TAG_OPEN_SETTINGS).performClick()
        composeTestRule.onNodeWithTag(TEST_TAG_SETTINGS, useUnmergedTree = true).assertExists()

        composeTestRule.runOnIdle { checkNotNull(sheetBackDispatcher).onBackPressed() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(TEST_TAG_LIST, useUnmergedTree = true).assertExists()
        assertEquals(0, dismissed)

        composeTestRule.runOnIdle { checkNotNull(sheetBackDispatcher).onBackPressed() }
        composeTestRule.waitUntil(timeoutMillis = 5_000) { dismissed == 1 }
    }
}
