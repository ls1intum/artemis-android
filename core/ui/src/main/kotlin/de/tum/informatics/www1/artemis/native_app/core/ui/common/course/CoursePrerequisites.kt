package de.tum.informatics.www1.artemis.native_app.core.ui.common.course

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.model.CoursePrerequisite
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.MarkdownText

/**
 * Lists the prerequisites of a course once the user expands them. Shows nothing for a course without prerequisites.
 */
@Composable
internal fun CoursePrerequisites(
    modifier: Modifier,
    prerequisites: List<CoursePrerequisite>
) {
    // The server sends them in random order.
    val listedPrerequisites = remember(prerequisites) {
        prerequisites
            .filter { it.title.isNotBlank() || it.description.isNotBlank() }
            .sortedBy { it.id }
    }
    if (listedPrerequisites.isEmpty()) return

    var isExpanded by rememberSaveable { mutableStateOf(false) }
    val expansionState = stringResource(
        if (isExpanded) R.string.course_prerequisites_expanded else R.string.course_prerequisites_collapsed
    )

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { isExpanded = !isExpanded }
                .semantics { stateDescription = expansionState }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.course_prerequisites_title),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )

            Icon(
                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null
            )
        }

        if (isExpanded) {
            Column(
                modifier = Modifier.padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listedPrerequisites.forEach { prerequisite ->
                    CoursePrerequisiteEntry(prerequisite)
                }
            }
        }
    }
}

@Composable
private fun CoursePrerequisiteEntry(prerequisite: CoursePrerequisite) {
    Column {
        if (prerequisite.title.isNotBlank()) {
            Text(
                text = prerequisite.title,
                style = MaterialTheme.typography.titleSmall
            )
        }

        if (prerequisite.description.isNotBlank()) {
            MarkdownText(
                markdown = prerequisite.description,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
