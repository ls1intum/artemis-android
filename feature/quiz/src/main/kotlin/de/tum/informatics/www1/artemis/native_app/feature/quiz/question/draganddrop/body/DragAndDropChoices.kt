package de.tum.informatics.www1.artemis.native_app.feature.quiz.question.draganddrop.body

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.feature.quiz.R
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.QuizQuestionData

/** Places and removes drag items without dragging, e.g. with TalkBack. An item is only placed on one location. */
@Composable
internal fun DragAndDropChoices(modifier: Modifier, data: QuizQuestionData.DragAndDropData.Editable) {
    val question = data.question
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.training_assign_without_drag),
            style = MaterialTheme.typography.titleMedium,
        )
        question.dropLocations.forEachIndexed { index, location ->
            key(location.id) {
                var expanded by remember { mutableStateOf(false) }
                val selected = data.dropLocationMapping[location]
                val selectedLabel =
                    selected?.text?.takeIf { it.isNotBlank() }
                        ?: selected?.let {
                            stringResource(
                                R.string.training_image_item,
                                question.dragItems.indexOf(it) + 1,
                            )
                        }
                        ?: stringResource(R.string.training_empty_target)
                Text(
                    stringResource(
                        R.string.training_target_position,
                        (location.posX ?: 0.0) / 2,
                        (location.posY ?: 0.0) / 2,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Box {
                    OutlinedButton(
                        onClick = { expanded = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(
                                R.string.training_target_selection,
                                index + 1,
                                selectedLabel,
                            )
                        )
                    }
                    DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.training_leave_empty)) },
                            onClick = {
                                expanded = false
                                data.onClearDropLocation(location.id)
                            },
                        )
                        question.dragItems.forEachIndexed { itemIndex, item ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            item.text?.takeIf { it.isNotBlank() }
                                                ?: stringResource(
                                                    R.string.training_image_item,
                                                    itemIndex + 1,
                                                )
                                        )
                                        item.pictureFilePath?.let { path ->
                                            DragItemUiElementContent(
                                                Modifier.padding(top = 4.dp),
                                                null,
                                                path,
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    expanded = false
                                    data.dropLocationMapping
                                        .filterValues { it.id == item.id }
                                        .keys
                                        .forEach { data.onClearDropLocation(it.id) }
                                    data.onDragItemIntoDropLocation(item.id, location.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
