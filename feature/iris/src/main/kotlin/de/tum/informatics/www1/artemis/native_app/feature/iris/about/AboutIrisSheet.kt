package de.tum.informatics.www1.artemis.native_app.feature.iris.about

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.feature.iris.R

private val abilities = listOf(
    R.string.iris_about_context_title to R.string.iris_about_context,
    R.string.iris_about_guided_title to R.string.iris_about_guided,
    R.string.iris_about_feedback_title to R.string.iris_about_feedback
)

private val expectations = listOf(
    R.string.iris_about_no_solutions_title to R.string.iris_about_no_solutions,
    R.string.iris_about_topic_title to R.string.iris_about_topic,
    R.string.iris_about_own_work_title to R.string.iris_about_own_work,
    R.string.iris_about_privacy_title to R.string.iris_about_privacy
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AboutIrisSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(Spacings.BottomSheetContentPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Heading(R.string.iris_about_meet)
            Text(stringResource(R.string.iris_about_subtitle))
            Text(stringResource(R.string.iris_about_description))
            Heading(R.string.iris_about_abilities)
            abilities.forEach { (title, text) -> Point(title, text) }
            Heading(R.string.iris_about_expectations)
            expectations.forEach { (title, text) -> Point(title, text) }
            Text(
                text = stringResource(R.string.iris_about_privacy_policy),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun Heading(@StringRes text: Int) {
    Text(
        modifier = Modifier.semantics { heading() },
        text = stringResource(text),
        style = MaterialTheme.typography.titleLarge
    )
}

@Composable
private fun Point(@StringRes title: Int, @StringRes text: Int) {
    Column {
        Text(text = stringResource(title), style = MaterialTheme.typography.titleSmall)
        Text(text = stringResource(text), style = MaterialTheme.typography.bodyMedium)
    }
}
