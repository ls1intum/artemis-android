package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class SwipeToReplyBoxTest : BaseComposeTest() {

    private val swipeBoxTag = "swipe box"
    private val contentHeight = 20.dp

    private val hapticFeedbackTypes = mutableListOf<HapticFeedbackType>()
    private var swipeCount = 0

    private val recordingHapticFeedback = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            hapticFeedbackTypes += hapticFeedbackType
        }
    }

    private fun setupSwipeBox() {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recordingHapticFeedback) {
                SwipeToReplyBox(
                    modifier = Modifier.testTag(swipeBoxTag),
                    enabled = true,
                    onSwipeToReply = { swipeCount++ }
                ) { contentModifier ->
                    // Lower than the 40 dp reply arrow, like a joined one line message.
                    Box(modifier = contentModifier.size(width = 300.dp, height = contentHeight))
                }
            }
        }
    }

    private fun TouchInjectionScope.moveHorizontallyBy(distanceDp: Float) {
        moveBy(Offset(distanceDp.dp.toPx(), 0f))
    }

    @Test
    fun `test GIVEN a message lower than the arrow WHEN swiping THEN its height does not change`() {
        setupSwipeBox()

        composeTestRule.onNodeWithTag(swipeBoxTag).performTouchInput {
            down(center)
            moveHorizontallyBy(-60f)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TEST_TAG_SWIPE_TO_REPLY_INDICATOR, useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag(swipeBoxTag).assertHeightIsEqualTo(contentHeight)

        composeTestRule.onNodeWithTag(swipeBoxTag).performTouchInput { up() }
    }

    @Test
    fun `test GIVEN a swipe WHEN crossing the threshold outwards and back THEN haptic feedback is given each time`() {
        setupSwipeBox()

        composeTestRule.onNodeWithTag(swipeBoxTag).performTouchInput {
            down(center)
            moveHorizontallyBy(-100f)
            moveHorizontallyBy(60f)
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(
            listOf(HapticFeedbackType.GestureThresholdActivate, HapticFeedbackType.SegmentTick),
            hapticFeedbackTypes
        )
        assertEquals(0, swipeCount)
    }

    @Test
    fun `test GIVEN an armed swipe WHEN releasing THEN only the threshold gives haptic feedback`() {
        setupSwipeBox()

        composeTestRule.onNodeWithTag(swipeBoxTag).performTouchInput {
            down(center)
            moveHorizontallyBy(-100f)
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(listOf(HapticFeedbackType.GestureThresholdActivate), hapticFeedbackTypes)
        assertEquals(1, swipeCount)
    }

    @Test
    fun `test GIVEN an armed swipe WHEN it is cancelled THEN only the threshold gives haptic feedback`() {
        setupSwipeBox()

        composeTestRule.onNodeWithTag(swipeBoxTag).performTouchInput {
            down(center)
            moveHorizontallyBy(-100f)
            cancel()
        }
        composeTestRule.waitForIdle()

        assertEquals(listOf(HapticFeedbackType.GestureThresholdActivate), hapticFeedbackTypes)
        assertEquals(0, swipeCount)
    }

    @Test
    fun `test GIVEN a finger held longer than a long press WHEN dragging afterwards THEN no swipe starts`() {
        setupSwipeBox()

        // The content does not consume the long press, like the message text: it is a TextView with its own listener.
        composeTestRule.onNodeWithTag(swipeBoxTag).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveHorizontallyBy(-60f)
            moveHorizontallyBy(-60f)
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(emptyList<HapticFeedbackType>(), hapticFeedbackTypes)
        assertEquals(0, swipeCount)
    }
}
