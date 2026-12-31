package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal const val TEST_TAG_MODEL_CANVAS = "model_review_canvas"
private const val MAX_ZOOM = 8f
private val DarkPage = Color(0xFF13161C)
private val Positive = Color(0xFF2E9E4F)
private val Negative = Color(0xFFD93A3A)
private val Neutral = Color(0xFF2F7DD1)

/** Shows a submitted model with its feedback. The model is drawn on the device. */
@Composable
internal fun ModelReviewCanvas(model: String?, feedback: List<ReviewFeedback>, selectedReference: String?, onSelect: (String) -> Unit) {
    if (model.isNullOrBlank()) { Text(stringResource(R.string.review_model_unavailable)); return }
    val dark = isSystemInDarkTheme()
    val result by produceState<Result<AssessedDiagram?>?>(null, model, dark) { value = Result.success(AssessedDiagram.render(model, dark)) }
    val drawn = result
    if (drawn != null && drawn.getOrNull() == null) { Text(stringResource(R.string.review_model_unavailable)); return }
    Box(Modifier.fillMaxWidth().height(520.dp).clipToBounds().background(if (dark) DarkPage else Color.White), contentAlignment = Alignment.Center) {
        val diagram = drawn?.getOrNull()
        if (diagram == null) CircularProgressIndicator() else DiagramCanvas(diagram, feedback, selectedReference, onSelect)
    }
}

/** The page position in the viewport: a page point p is shown at p * scale + offset. */
private data class Viewport(val scale: Float, val offset: Offset) {
    fun toPage(point: Offset) = (point - offset) / scale
}

private class Drawing(val bitmap: Bitmap, val viewport: Viewport)

@Composable
private fun DiagramCanvas(diagram: AssessedDiagram, feedback: List<ReviewFeedback>, selectedReference: String?, onSelect: (String) -> Unit) {
    val page = remember(diagram) { DiagramPage(diagram.pdf) }
    DisposableEffect(page) { onDispose { page.close() } }
    val currentFeedback by rememberUpdatedState(feedback)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val description = stringResource(R.string.review_assessed_work)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val size = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val fit = remember(diagram, size) {
            val scale = minOf(size.width / diagram.width, size.height / diagram.height)
            Viewport(scale, Offset((size.width - diagram.width * scale) / 2, (size.height - diagram.height * scale) / 2))
        }
        var viewport by remember(fit) { mutableStateOf(fit) }
        var drawing by remember(page) { mutableStateOf<Drawing?>(null) }
        LaunchedEffect(page, viewport, size) {
            // The previous drawing is stretched during a gesture. Draw a sharp one when it pauses.
            if (drawing != null) delay(80)
            val target = viewport
            val bitmap = withContext(Dispatchers.Default) { page.draw(size.width.toInt(), size.height.toInt(), target.scale, target.offset.x, target.offset.y) }
            if (bitmap != null) drawing = Drawing(bitmap, target)
        }

        fun zoom(factor: Float, pan: Offset, center: Offset) {
            val scale = (viewport.scale * factor).coerceIn(fit.scale, fit.scale * MAX_ZOOM)
            val moved = center - viewport.toPage(center) * scale + pan
            viewport = Viewport(scale, Offset(
                limit(moved.x, diagram.width * scale, size.width),
                limit(moved.y, diagram.height * scale, size.height),
            ))
        }

        val transform = rememberTransformableState { centroid, factor, pan, _ -> zoom(factor, pan, centroid) }
        val actions = feedback.mapNotNull { item ->
            val reference = item.reference ?: return@mapNotNull null
            val region = diagram.regions.find { it.id == elementIdOf(reference) } ?: return@mapNotNull null
            CustomAccessibilityAction(region.label.ifBlank { item.title ?: description }) { onSelect(reference); true }
        }
        Canvas(
            Modifier.fillMaxSize().testTag(TEST_TAG_MODEL_CANVAS)
                .semantics { contentDescription = description; customActions = actions }
                // While the whole diagram is visible, one finger scrolls the surrounding page.
                .transformable(transform, canPan = { viewport.scale > fit.scale })
                .pointerInput(diagram, fit) {
                    detectTapGestures(
                        onDoubleTap = { point -> if (viewport.scale > fit.scale) viewport = fit else zoom(2.5f, Offset.Zero, point) },
                        onTap = { point ->
                            val target = viewport.toPage(point)
                            val id = diagram.elementAt(target.x, target.y, 24.dp.toPx() / viewport.scale)
                            currentFeedback.firstNotNullOfOrNull { item -> item.reference?.takeIf { elementIdOf(it) == id } }?.let(currentOnSelect)
                        },
                    )
                },
        ) {
            drawing?.let { drawn ->
                val factor = viewport.scale / drawn.viewport.scale
                val shift = viewport.offset - drawn.viewport.offset * factor
                withTransform({ translate(shift.x, shift.y); scale(factor, factor, Offset.Zero) }) { drawImage(drawn.bitmap.asImageBitmap()) }
            }
            withTransform({ translate(viewport.offset.x, viewport.offset.y); scale(viewport.scale, viewport.scale, Offset.Zero) }) {
                feedback.forEach { item ->
                    val id = item.reference?.let(::elementIdOf) ?: return@forEach
                    diagram.regions.find { it.id == id }?.let { highlight(it, item, item.reference == selectedReference) }
                }
            }
        }
    }
}

/** Keeps the page inside the viewport, or centered if it is smaller. */
private fun limit(offset: Float, content: Float, viewport: Float): Float =
    if (content <= viewport) (viewport - content) / 2 else offset.coerceIn(viewport - content, 0f)

/** The selected element differs by the width of its outline and not only by color. */
private fun DrawScope.highlight(region: DiagramRegion, feedback: ReviewFeedback, selected: Boolean) {
    val credits = feedback.credits
    val positive = if (credits != null) (credits > 0).takeIf { credits != 0.0 } else feedback.positive
    val color = when (positive) { true -> Positive; false -> Negative; null -> Neutral }
    val stroke = Stroke(if (selected) 6f else 3f)
    val rect = region.rect
    if (rect != null) {
        val gap = stroke.width / 2
        drawRect(color, Offset(rect.x - gap, rect.y - gap), Size(rect.width + 2 * gap, rect.height + 2 * gap), style = stroke)
    } else if (region.points.isNotEmpty()) {
        val path = Path().apply {
            moveTo(region.points.first().x, region.points.first().y)
            region.points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, color, style = stroke)
    }
}
