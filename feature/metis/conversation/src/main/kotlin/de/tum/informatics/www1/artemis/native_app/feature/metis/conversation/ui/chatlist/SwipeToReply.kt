package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

internal const val TEST_TAG_SWIPE_TO_REPLY_INDICATOR = "TEST_TAG_SWIPE_TO_REPLY_INDICATOR"

internal object SwipeToReplyDefaults {
    /** Distance from touch-down after which the visual feedback starts, as the minimum distance on iOS. */
    val ActivationDistance = 30.dp

    /** Distance from touch-down after which releasing opens the thread. */
    val TriggerDistance = 70.dp
}

/**
 * Swipe to reply as on iOS: dragging the message towards the start edge (to the left in LTR) grows a reply arrow
 * in on the trailing edge and blurs the message. Crossing [SwipeToReplyDefaults.TriggerDistance] arms the gesture
 * (with haptic feedback in both directions); releasing while armed calls [onSwipeToReply], otherwise the feedback
 * springs back. The message itself does not move, as on iOS.
 *
 * RTL: the gesture is mirrored logically. The arrow sits on the trailing edge (the left in RTL), so the swipe goes
 * towards the start edge, i.e. to the right.
 *
 * Recognition uses the platform touch slop and requires a horizontally dominant movement, so vertical list
 * scrolling and stationary taps and long presses keep working. The message body is a TextView in an AndroidView;
 * it receives events in the Final pass, after this detector consumed them in the Main pass, and therefore gets
 * ACTION_CANCEL once the swipe takes over (the same mechanism the list scroll relies on). Known limits: a nested
 * horizontal scroller (the reaction row) keeps its own drags, and a swipe starting at the screen edge may be taken
 * by the system back gesture. A second finger cancels the swipe only when it touches this message.
 */
@Composable
internal fun SwipeToReplyBox(
    modifier: Modifier,
    enabled: Boolean,
    onSwipeToReply: () -> Unit,
    content: @Composable (contentModifier: Modifier) -> Unit
) {
    val localDensity = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val hapticFeedback = LocalHapticFeedback.current
    val currentOnSwipeToReply by rememberUpdatedState(onSwipeToReply)

    val activationPx = with(localDensity) { SwipeToReplyDefaults.ActivationDistance.toPx() }
    val triggerPx = with(localDensity) { SwipeToReplyDefaults.TriggerDistance.toPx() }

    // Only read in the draw phase and in derived states, so moving the finger does not recompose the message.
    var dragDistance by remember { mutableFloatStateOf(0f) }
    val releaseDistance = remember { Animatable(0f) }
    var isArmed by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    val displayedDistance: () -> Float = remember { { max(dragDistance, releaseDistance.value) } }
    val isIndicatorVisible by remember { derivedStateOf { displayedDistance() > 0f } }

    val gestureModifier = if (enabled) {
        Modifier.pointerInput(layoutDirection, triggerPx) {
            val towardsStart = if (layoutDirection == LayoutDirection.Ltr) -1f else 1f

            fun update(change: PointerInputChange, downX: Float) {
                // Signed displacement from touch-down, positive towards the start edge.
                val displacement = (change.position.x - downX) * towardsStart
                dragDistance = max(displacement, 0f)
                val shouldBeArmed = displacement > triggerPx
                if (shouldBeArmed != isArmed) {
                    isArmed = shouldBeArmed
                    hapticFeedback.performHapticFeedback(
                        if (shouldBeArmed) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick
                    )
                }
            }

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                isArmed = false

                val drag = awaitTouchSlopOrCancellation(down.id) { change, overSlop ->
                    // Leave vertically dominant movements to the list. After a long press the action sheet is open. The
                    // message text (a TextView) handles its long press without consuming the events here, so check the time.
                    val isLongPress = change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
                    if (abs(overSlop.x) > abs(overSlop.y) && !isLongPress) {
                        change.consume()
                    }
                } ?: return@awaitEachGesture
                // The slop detector may switch to another finger; its position is unrelated to this touch-down.
                if (drag.id != down.id) return@awaitEachGesture

                var released = false
                try {
                    update(drag, down.position.x)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || event.changes.count { it.pressed } > 1) break

                        if (change.changedToUpIgnoreConsumed()) {
                            // A cancelled gesture arrives as consumed synthetic up events.
                            released = !change.isConsumed
                            break
                        }
                        if (change.isConsumed) break

                        update(change, down.position.x)
                        change.consume()
                    }
                } finally {
                    val shouldTrigger = released && isArmed
                    isArmed = false
                    val lastDistance = dragDistance
                    // Hand the feedback over to the release animation without a frame at zero.
                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        releaseDistance.snapTo(lastDistance)
                        dragDistance = 0f
                        releaseDistance.animateTo(0f, tween(durationMillis = 200))
                    }
                    if (shouldTrigger) {
                        currentOnSwipeToReply()
                    }
                }
            }
        }
    } else {
        Modifier
    }

    val contentModifier = Modifier.graphicsLayer {
        val blurRadius = max(displayedDistance() - activationPx, 0f) * 0.15f
        renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurRadius > 0f) {
            BlurEffect(blurRadius, blurRadius, TileMode.Decal)
        } else {
            null
        }
    }

    Box(modifier = modifier.then(gestureModifier)) {
        content(contentModifier)

        if (isIndicatorVisible) {
            val indicatorDirection = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
            // matchParentSize and requiredSize keep the arrow from changing the size of the message row.
            Box(
                modifier = Modifier.matchParentSize(),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .requiredSize(40.dp)
                        .graphicsLayer {
                            // Same curves as iOS, with points taken as dp.
                            val distanceDp = displayedDistance() / density
                            val progress = distanceDp - 35f
                            alpha = (progress * 0.05f).coerceIn(0f, 1f)
                            val scale = (progress * 0.03f).coerceIn(0f, 1f)
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(if (indicatorDirection > 0f) 1f else 0f, 0.5f)
                            translationX = indicatorDirection * 200f * exp((-distanceDp - 15f) / 30f) * density
                        }
                        .testTag(TEST_TAG_SWIPE_TO_REPLY_INDICATOR),
                    imageVector = Icons.AutoMirrored.Filled.Reply,
                    contentDescription = null,
                    tint = if (isArmed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
