package de.tum.informatics.www1.artemis.native_app.feature.settings.ui.ai_experience

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.collectArtemisContextAsState
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.NavigationBackButton
import de.tum.informatics.www1.artemis.native_app.core.ui.date.DateFormats
import de.tum.informatics.www1.artemis.native_app.core.ui.pagePadding
import de.tum.informatics.www1.artemis.native_app.feature.settings.R
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import org.koin.androidx.compose.koinViewModel
import java.util.Date

private enum class AiOption(
    val decision: AiSelectionDecision,
    val icon: ImageVector,
    @param:StringRes val title: Int,
    @param:StringRes val badge: Int?,
    @param:StringRes val description: Int,
    val features: List<Int>
) {
    Cloud(
        decision = AiSelectionDecision.CloudAi,
        icon = Icons.Default.Cloud,
        title = R.string.ai_experience_cloud_title,
        badge = R.string.ai_experience_badge_recommended,
        description = R.string.ai_experience_cloud_description,
        features = listOf(
            R.string.ai_experience_cloud_feature_models,
            R.string.ai_experience_cloud_feature_quality,
            R.string.ai_experience_cloud_feature_speed,
            R.string.ai_experience_cloud_feature_processing,
            R.string.ai_experience_feature_storage
        )
    ),
    Local(
        decision = AiSelectionDecision.LocalAi,
        icon = Icons.Default.Dns,
        title = R.string.ai_experience_local_title,
        badge = R.string.ai_experience_badge_experimental,
        description = R.string.ai_experience_local_description,
        features = listOf(
            R.string.ai_experience_local_feature_models,
            R.string.ai_experience_local_feature_quality,
            R.string.ai_experience_local_feature_speed,
            R.string.ai_experience_local_feature_processing,
            R.string.ai_experience_feature_storage
        )
    ),
    None(
        decision = AiSelectionDecision.NoAi,
        icon = Icons.Default.Block,
        title = R.string.ai_experience_none_title,
        badge = null,
        description = R.string.ai_experience_none_description,
        features = emptyList()
    )
}

@Composable
internal fun AiExperienceScreen(
    modifier: Modifier,
    viewModel: AiExperienceViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsState()
    val linkOpener = LocalLinkOpener.current
    val artemisContext by LocalArtemisContextProvider.current.collectArtemisContextAsState()

    AiExperienceScreen(
        modifier = modifier,
        state = state,
        onSelect = viewModel::select,
        onReload = viewModel::reload,
        onLearnMore = {
            linkOpener.openLink(
                URLBuilder(artemisContext.serverUrl).appendPathSegments("ai-experience-info").buildString()
            )
        }
    )
}

@Composable
internal fun AiExperienceScreen(
    modifier: Modifier = Modifier,
    state: AiExperienceState,
    onSelect: (AiSelectionDecision) -> Unit,
    onReload: () -> Unit,
    onLearnMore: () -> Unit
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(id = R.string.ai_experience_title)) },
                navigationIcon = { NavigationBackButton() }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .consumeWindowInsets(WindowInsets.systemBars)
                .pagePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                modifier = Modifier.semantics { heading() },
                text = stringResource(id = R.string.ai_experience_header),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(text = stringResource(id = R.string.ai_experience_subtitle))

            if (state.activity != AiExperienceState.Activity.Idle) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            state.problem?.let { ProblemNotice(problem = it, onReload = onReload) }

            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AiOption.entries.forEach { option ->
                    AiOptionCard(
                        option = option,
                        isSelected = state.selection == option.decision,
                        isEnabled = state.activity != AiExperienceState.Activity.Saving,
                        onClick = { onSelect(option.decision) }
                    )
                }
            }

            state.lastChanged?.let { lastChanged ->
                Text(
                    text = stringResource(
                        id = R.string.ai_experience_last_changed,
                        DateFormats.DefaultDateAndTime.format.format(Date(lastChanged.toEpochMilliseconds()))
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Text(
                text = stringResource(id = R.string.ai_experience_privacy),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = stringResource(id = R.string.ai_experience_privacy_warning),
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = onLearnMore) {
                Text(text = stringResource(id = R.string.ai_experience_learn_more))
            }
        }
    }
}

@Composable
private fun ProblemNotice(problem: AiExperienceState.Problem, onReload: () -> Unit) {
    Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(
            text = stringResource(
                id = when (problem) {
                    AiExperienceState.Problem.LoadFailed -> R.string.ai_experience_load_failed
                    AiExperienceState.Problem.NotSaved -> R.string.ai_experience_not_saved
                    AiExperienceState.Problem.Unconfirmed -> R.string.ai_experience_unconfirmed
                    AiExperienceState.Problem.Unknown -> R.string.ai_experience_unknown
                }
            ),
            color = MaterialTheme.colorScheme.error
        )
        if (problem != AiExperienceState.Problem.NotSaved) {
            TextButton(onClick = onReload) {
                Text(text = stringResource(id = R.string.ai_experience_reload))
            }
        }
    }
}

@Composable
private fun AiOptionCard(
    option: AiOption,
    isSelected: Boolean,
    isEnabled: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = isSelected,
                enabled = isEnabled,
                role = Role.RadioButton,
                onClick = onClick
            ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(imageVector = option.icon, contentDescription = null)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(id = option.title),
                        style = MaterialTheme.typography.titleMedium
                    )
                    option.badge?.let { badge ->
                        Text(
                            text = stringResource(id = badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (isSelected) {
                    // The radio button role already announces the selection.
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                text = stringResource(id = option.description),
                style = MaterialTheme.typography.bodyMedium
            )
            option.features.forEach { feature ->
                Text(
                    text = stringResource(id = R.string.ai_experience_feature_item, stringResource(id = feature)),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
