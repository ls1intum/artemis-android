package de.tum.informatics.www1.artemis.native_app.feature.calendar.configuration

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.ArtemisTopAppBar
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.NavigationBackButton
import de.tum.informatics.www1.artemis.native_app.feature.calendar.R
import de.tum.informatics.www1.artemis.native_app.feature.calendar.configuration.CalendarWidgetConfigurationViewModel.State

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarWidgetConfigurationScreen(
    state: State,
    onChoose: (SessionToken, Course) -> Unit,
    onRetry: () -> Unit,
    onOpenApp: () -> Unit,
    onNavigateBack: () -> Unit
) {
    Scaffold(
        topBar = {
            ArtemisTopAppBar(
                title = { Text(stringResource(R.string.calendar_widget_configuration_title)) },
                navigationIcon = { NavigationBackButton(onNavigateBack = onNavigateBack) }
            )
        }
    ) { padding ->
        when (state) {
            State.Loading, State.Saved -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }

            State.SignedOut -> Message(
                text = stringResource(R.string.calendar_widget_configuration_signed_out),
                buttonText = stringResource(R.string.calendar_widget_configuration_open_app),
                onClick = onOpenApp,
                padding = padding
            )

            State.Failed -> Message(
                text = stringResource(R.string.calendar_widget_configuration_failed),
                buttonText = stringResource(R.string.calendar_widget_configuration_retry),
                onClick = onRetry,
                padding = padding
            )

            is State.Courses -> if (state.courses.isEmpty()) {
                Message(
                    text = stringResource(R.string.calendar_widget_configuration_no_courses),
                    buttonText = stringResource(R.string.calendar_widget_configuration_open_app),
                    onClick = onOpenApp,
                    padding = padding
                )
            } else {
                CourseList(state.courses, padding) { onChoose(state.token, it) }
            }
        }
    }
}

@Composable
private fun CourseList(courses: List<Course>, padding: PaddingValues, onChoose: (Course) -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
        items(courses) { course ->
            ListItem(
                headlineContent = { Text(course.title) },
                modifier = Modifier.clickable(role = Role.Button) { onChoose(course) }
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun Message(text: String, buttonText: String, onClick: () -> Unit, padding: PaddingValues) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = text, textAlign = TextAlign.Center)
        Button(onClick = onClick) { Text(buttonText) }
    }
}
