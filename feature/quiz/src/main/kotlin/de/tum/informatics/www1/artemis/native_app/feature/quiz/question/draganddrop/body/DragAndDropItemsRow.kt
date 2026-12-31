package de.tum.informatics.www1.artemis.native_app.feature.quiz.question.draganddrop.body

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import de.tum.informatics.www1.artemis.native_app.feature.quiz.R
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.google.accompanist.flowlayout.FlowRow
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion

private val dragItemRowBackgroundColor: Color
    @Composable get() = if (isSystemInDarkTheme()) Color.DarkGray else Color.LightGray

internal sealed interface DragAndDropDragItemsRowType {
    object ViewOnly : DragAndDropDragItemsRowType

    /**
     * @property onClick shows how to place an item without dragging it, null if this is not possible at the moment
     */
    data class Editable(
        val onDragRelease: (DragAndDropQuizQuestion.DragItem) -> Unit,
        val onClick: (() -> Unit)? = null
    ) : DragAndDropDragItemsRowType
}

@Composable
internal fun DragAndDropAvailableDragItemsContainer(
    modifier: Modifier,
    question: DragAndDropQuizQuestion,
    dragItems: List<DragAndDropQuizQuestion.DragItem>,
    type: DragAndDropDragItemsRowType
) {
    Box(
        modifier = modifier
            .background(dragItemRowBackgroundColor)
            .zIndex(10f)
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .zIndex(10f),
            mainAxisSpacing = 8.dp,
            crossAxisSpacing = 8.dp
        ) {
            dragItems.forEach { dragItem ->
                val dragItemUiElement = @Composable { itemModifier: Modifier ->
                    DragItemUiElement(
                        modifier = itemModifier,
                        text = dragItem.text,
                        pictureFilePath = dragItem.pictureFilePath,
                        pictureDescription = question.getPictureDescription(dragItem),
                    )
                }

                when (type) {
                    is DragAndDropDragItemsRowType.Editable -> {
                        DragItemDraggableContainer(
                            modifier = Modifier.zIndex(10f),
                            dragItem = dragItem,
                            onDragRelease = { type.onDragRelease(dragItem) }
                        ) {
                            dragItemUiElement(
                                if (type.onClick == null) Modifier
                                else Modifier.clickable(
                                    onClickLabel = stringResource(R.string.quiz_participation_drag_and_drop_go_to_choices),
                                    onClick = type.onClick
                                )
                            )
                        }
                    }
                    DragAndDropDragItemsRowType.ViewOnly -> {
                        val invalid = stringResource(R.string.quiz_review_invalid)
                        Column(Modifier.semantics { if (dragItem.invalid) stateDescription = invalid }) {
                            dragItemUiElement(Modifier)
                            if (dragItem.invalid) Text(invalid)
                        }
                    }
                }
            }
        }
    }
}
