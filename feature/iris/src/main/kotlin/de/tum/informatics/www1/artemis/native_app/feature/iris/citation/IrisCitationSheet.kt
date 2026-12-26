package de.tum.informatics.www1.artemis.native_app.feature.iris.citation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.MarkdownText
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisCitationSource
import kotlinx.coroutines.launch

/**
 * @param findDestination checks whether the page still shows what Iris meant. Only the last request opens something,
 * and closing the sheet cancels it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IrisCitationSheet(
    citations: List<IrisCitation>,
    sources: Map<Long, IrisCitationSource>,
    findDestination: suspend (IrisCitation, IrisCitationSource) -> IrisDestination,
    onOpen: (IrisDestination) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var openingCitation: Int? by remember { mutableStateOf(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(Spacings.BottomSheetContentPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            citations.forEachIndexed { index, citation ->
                if (index > 0) HorizontalDivider()
                val source = citation.lectureUnit(sources)
                CitationDetails(
                    citation = citation,
                    source = source,
                    isOpening = openingCitation == index,
                    onOpen = if (source == null || !citation.hasPosition) {
                        null
                    } else {
                        {
                            if (openingCitation == null) {
                                openingCitation = index
                                scope.launch {
                                    onOpen(findDestination(citation, source))
                                    onDismiss()
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun CitationDetails(
    citation: IrisCitation,
    source: IrisCitationSource?,
    isOpening: Boolean,
    onOpen: (() -> Unit)?
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = citation.kind.icon, contentDescription = null)
            Text(text = citation.displayTitle(), style = MaterialTheme.typography.titleMedium)
        }
        if (citation.summary.isNotEmpty()) MarkdownText(markdown = citation.summary)
        source?.lectureUnitTitle?.takeIf { it.isNotBlank() }?.let { SourceLine(stringResource(R.string.iris_citation_unit, it)) }
        source?.lectureTitle?.takeIf { it.isNotBlank() }?.let { SourceLine(stringResource(R.string.iris_citation_lecture, it)) }
        if (onOpen != null) {
            TextButton(onClick = onOpen) {
                if (isOpening) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.iris_citation_open))
                }
            }
        }
    }
}

@Composable
private fun SourceLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
internal fun IrisCitation.displayTitle(): String = title.ifEmpty {
    stringResource(if (kind == IrisCitation.Kind.Faq) R.string.iris_citation_faq else R.string.iris_citation_source)
}

private val IrisCitation.Kind.icon: ImageVector
    get() = when (this) {
        IrisCitation.Kind.Slide -> Icons.AutoMirrored.Filled.Article
        IrisCitation.Kind.Video -> Icons.Default.PlayArrow
        IrisCitation.Kind.Faq -> Icons.AutoMirrored.Filled.HelpOutline
        IrisCitation.Kind.Other -> Icons.Default.Link
    }
