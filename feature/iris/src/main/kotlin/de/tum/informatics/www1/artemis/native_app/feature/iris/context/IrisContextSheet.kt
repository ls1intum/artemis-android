package de.tum.informatics.www1.artemis.native_app.feature.iris.context

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.icon
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IrisContextSheet(
    courseId: Long,
    selected: IrisContext?,
    onSelect: (IrisContext) -> Unit,
    onDismiss: () -> Unit
) {
    val viewModel = koinViewModel<IrisContextViewModel>(key = "irisContexts|$courseId") { parametersOf(courseId) }
    val contexts by viewModel.contexts.collectAsState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        IrisContextList(contexts = contexts, selected = selected, onRetry = viewModel::load) { context ->
            onSelect(context)
            onDismiss()
        }
    }
}

@Composable
internal fun IrisContextList(
    contexts: DataState<List<IrisContext>>,
    selected: IrisContext?,
    onRetry: () -> Unit,
    onSelect: (IrisContext) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Spacings.ScreenHorizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            modifier = Modifier.semantics { heading() },
            text = stringResource(R.string.iris_context_select),
            style = MaterialTheme.typography.titleLarge
        )
        OutlinedTextField(
            modifier = Modifier.fillMaxWidth(),
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.iris_context_search)) },
            singleLine = true
        )
        BasicDataStateUi(
            modifier = Modifier.weight(1f),
            dataState = contexts,
            loadingText = stringResource(R.string.iris_context_loading),
            failureText = stringResource(R.string.iris_context_failed),
            retryButtonText = stringResource(R.string.iris_try_again),
            enablePullToRefresh = false,
            onClickRetry = onRetry
        ) { all ->
            val matching = all.filter { it.name.orEmpty().contains(query.trim(), ignoreCase = true) }
            val (lectures, exercises) = matching.partition { it.mode == IrisChatMode.Lecture }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (matching.isEmpty()) {
                    item { Text(stringResource(R.string.iris_context_none)) }
                }
                section(R.string.iris_context_lectures, lectures, selected, onSelect)
                section(R.string.iris_context_exercises, exercises, selected, onSelect)
            }
        }
    }
}

private fun LazyListScope.section(
    title: Int,
    contexts: List<IrisContext>,
    selected: IrisContext?,
    onSelect: (IrisContext) -> Unit
) {
    if (contexts.isEmpty()) return
    item(key = title) {
        Text(
            modifier = Modifier
                .padding(top = 16.dp, bottom = 4.dp)
                .semantics { heading() },
            text = stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
    items(items = contexts, key = { "${it.mode} ${it.entityId}" }) { context ->
        val isSelected = context.isSameAs(selected)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(selected = isSelected) { onSelect(context) }
                .padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = context.mode.icon, contentDescription = null)
            Text(modifier = Modifier.weight(1f), text = context.displayName())
            if (isSelected) Icon(imageVector = Icons.Default.Check, contentDescription = null)
        }
    }
}

@Composable
internal fun IrisContext.displayName(): String = name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.iris_untitled)
