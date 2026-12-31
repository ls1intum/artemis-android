package de.tum.informatics.www1.artemis.native_app.feature.lectureview.lecture_units

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnit
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitAttachmentVideo
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitExercise
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitOnline
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitText
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitUnknown
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.RoundGreenCheckbox
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.ExerciseListItem
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.R

internal const val TEST_TAG_CHECKBOX_LECTURE_UNIT_COMPLETED = "Checkbox Lecture Unit Completed"

@Composable
internal fun LectureUnitHeader(
    modifier: Modifier,
    lectureUnit: LectureUnit,
    onClickExercise: (exerciseId: Long) -> Unit,
    onMarkAsCompleted: (isCompleted: Boolean) -> Unit,
    onHeaderClick: () -> Unit
) {
    val (icon, text) = when (lectureUnit) {
        is LectureUnitAttachmentVideo -> {
            val icon = if (lectureUnit.hasVideo) {
                Icons.Default.Videocam
            } else {
                Icons.Default.Description
            }
            val text = if (lectureUnit.hasVideo) {
                R.string.lecture_view_lecture_unit_type_video
            } else {
                R.string.lecture_view_lecture_unit_type_attachment
            }
            icon to text
        }
        is LectureUnitExercise -> {
            val exercise = lectureUnit.exercise ?: return
            val exerciseId = exercise.id ?: return
            ExerciseListItem(
                modifier = modifier,
                exercise = exercise,
                onClickExercise = { onClickExercise(exerciseId) }
            )
            return
        }
        is LectureUnitOnline -> Icons.Default.Link to R.string.lecture_view_lecture_unit_type_online
        is LectureUnitText -> Icons.AutoMirrored.Default.Assignment to R.string.lecture_view_lecture_unit_type_text
        is LectureUnitUnknown -> Icons.Default.QuestionMark to R.string.lecture_view_lecture_unit_type_unknown
    }

    val name = lectureUnit.name ?: stringResource(id = text)

    Card(
        modifier = modifier,
        onClick = {
            onMarkAsCompleted(true)
            onHeaderClick()
        }
    ) {
        Row(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(vertical = 8.dp, horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                modifier = Modifier.size(32.dp),
                imageVector = icon,
                contentDescription = null
            )

            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                RoundGreenCheckbox(
                    modifier = Modifier.testTag(TEST_TAG_CHECKBOX_LECTURE_UNIT_COMPLETED),
                    checked = lectureUnit.completed,
                    onCheckedChange = { isChecked ->
                        onMarkAsCompleted(isChecked)
                    },
                    description = stringResource(R.string.lecture_view_lecture_unit_completed, name)
                )
            }
        }
    }
}
