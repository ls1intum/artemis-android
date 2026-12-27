package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.MarkdownText
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.citation.IrisCitedText
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSender
import kotlinx.coroutines.launch

@Composable
internal fun IrisMessageRow(
    message: IrisMessage,
    courseId: Long,
    onRate: (messageId: Long, isHelpful: Boolean) -> Unit,
    onOpenDestination: (IrisDestination) -> Unit
) {
    if (message.sender == IrisSender.User) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            MarkdownText(
                modifier = Modifier
                    .padding(start = 48.dp)
                    .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                markdown = message.text,
                style = MaterialTheme.typography.bodyLarge
            )
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            message.content.forEachIndexed { index, content ->
                when (content) {
                    is IrisContent.Text -> IrisAnswerText(message, index, content)
                    is IrisContent.ContextSwitch -> ContextSwitchDivider(content, courseId, onOpenDestination)
                    is IrisContent.PointOut -> PointOutChip(content, courseId, onOpenDestination)
                    is IrisContent.Quiz -> QuizCard(content)
                }
            }
            if (message.isAnswer && message.id != null) {
                AnswerActions(
                    text = remember(message.text) { IrisCitedText.parse(message.text).withoutSources() },
                    helpful = message.helpful,
                    onRate = { isHelpful -> onRate(message.id, isHelpful) }
                )
            }
        }
    }
}

@Composable
private fun AnswerActions(text: String, helpful: Boolean?, onRate: (isHelpful: Boolean) -> Unit) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val label = stringResource(R.string.iris_answer)

    Row {
        IconButton(
            onClick = {
                coroutineScope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text))) }
            }
        ) {
            ActionIcon(Icons.Default.ContentCopy, stringResource(R.string.iris_copy))
        }
        IconButton(
            onClick = {
                val intent = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(intent, null))
            }
        ) {
            ActionIcon(Icons.Default.Share, stringResource(R.string.iris_share))
        }
        // The server cannot take a rating back, only change it.
        IconToggleButton(checked = helpful == true, onCheckedChange = { if (helpful != true) onRate(true) }) {
            ActionIcon(
                if (helpful == true) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                stringResource(R.string.iris_rate_helpful)
            )
        }
        IconToggleButton(checked = helpful == false, onCheckedChange = { if (helpful != false) onRate(false) }) {
            ActionIcon(
                if (helpful == false) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                stringResource(R.string.iris_rate_unhelpful)
            )
        }
    }
}

@Composable
private fun ActionIcon(imageVector: ImageVector, contentDescription: String) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
