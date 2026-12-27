package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent.ContextSwitch.Transition

/**
 * Marks from where on the chat is about another lecture or exercise.
 */
@Composable
internal fun ContextSwitchDivider(
    contextSwitch: IrisContent.ContextSwitch,
    courseId: Long,
    onOpenDestination: (IrisDestination) -> Unit
) {
    val name = contextSwitch.name.orEmpty()
    val text = when (contextSwitch.transition) {
        Transition.Added -> stringResource(R.string.iris_context_added, name)
        Transition.Changed -> stringResource(R.string.iris_context_changed, name)
        Transition.Removed -> stringResource(R.string.iris_context_removed)
    }
    val destination = contextSwitch.destination(courseId)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f))
        if (destination == null) {
            Text(
                modifier = Modifier.weight(4f, fill = false),
                text = text,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            TextButton(modifier = Modifier.weight(4f, fill = false), onClick = { onOpenDestination(destination) }) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(modifier = Modifier.weight(1f))
    }
}

internal fun IrisContent.ContextSwitch.destination(courseId: Long): IrisDestination? = when {
    transition == Transition.Removed || entityId == null -> null
    mode == IrisChatMode.Lecture -> IrisDestination.Lecture(courseId, entityId)
    mode == IrisChatMode.TextExercise || mode == IrisChatMode.ProgrammingExercise -> IrisDestination.Exercise(entityId)
    else -> null
}

/**
 * A slide or a position in a video Iris points at.
 */
@Composable
internal fun PointOutChip(
    pointOut: IrisContent.PointOut,
    courseId: Long,
    onOpenDestination: (IrisDestination) -> Unit
) {
    val destination = pointOut.destination(courseId)
    val page = pointOut.displayPage ?: pointOut.page
    val time = pointOut.seconds?.let { DateUtils.formatElapsedTime(it.toLong()) }
    val position = when {
        page != null && time != null -> stringResource(R.string.iris_point_out_page_and_time, page, time)
        page != null -> stringResource(R.string.iris_point_out_page, page)
        else -> stringResource(R.string.iris_point_out_time, time.orEmpty())
    }
    AssistChip(
        onClick = { destination?.let(onOpenDestination) },
        enabled = destination != null,
        leadingIcon = { Icon(imageVector = Icons.Default.MyLocation, contentDescription = null) },
        label = {
            Text(pointOut.lectureUnitName?.let { stringResource(R.string.iris_point_out_in_unit, position, it) } ?: position)
        }
    )
}

/**
 * A position in a video cannot be opened yet, so the unit is opened then.
 */
internal fun IrisContent.PointOut.destination(courseId: Long): IrisDestination? = when {
    lectureId == null -> null
    page != null -> IrisDestination.Slide(courseId, lectureUnitId, page)
    else -> IrisDestination.LectureUnit(courseId, lectureId, lectureUnitId, page = null)
}

@Composable
internal fun QuizCard(quiz: IrisContent.Quiz) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        quiz.questions.forEach { question ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = question.text, style = MaterialTheme.typography.titleMedium)
                    question.options.forEachIndexed { index, option ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(text = ('A' + index % 26).toString(), fontWeight = FontWeight.Bold)
                            Text(option)
                        }
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.iris_quiz_answer_in_browser),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
