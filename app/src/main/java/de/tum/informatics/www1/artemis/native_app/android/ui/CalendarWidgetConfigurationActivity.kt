package de.tum.informatics.www1.artemis.native_app.android.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.tum.informatics.www1.artemis.native_app.android.ui.theme.AppTheme
import de.tum.informatics.www1.artemis.native_app.feature.calendar.configuration.CalendarWidgetConfigurationScreen
import de.tum.informatics.www1.artemis.native_app.feature.calendar.configuration.CalendarWidgetConfigurationViewModel
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetIntents
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.parameter.parametersOf

/**
 * Asks for the course of a calendar widget when it is added or changed.
 */
class CalendarWidgetConfigurationActivity : AppCompatActivity() {

    private val widgetId: Int
        get() = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)

    private val viewModel: CalendarWidgetConfigurationViewModel by viewModel { parametersOf(widgetId) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Unless a course is chosen, a new widget is not added and an existing one keeps its course.
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(RESULT_CANCELED, result)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        setContent {
            AppTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()

                LaunchedEffect(state) {
                    if (state == CalendarWidgetConfigurationViewModel.State.Saved) {
                        setResult(RESULT_OK, result)
                        finish()
                    }
                }

                CalendarWidgetConfigurationScreen(
                    state = state,
                    onChoose = viewModel::choose,
                    onRetry = viewModel::retry,
                    onOpenApp = {
                        startActivity(
                            CalendarWidgetIntents.openApp(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    onNavigateBack = ::finish
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) viewModel.onReturn()
    }
}
