package de.tum.informatics.www1.artemis.native_app.feature.calendar

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.feature.calendar.configuration.CalendarWidgetConfigurationViewModel
import de.tum.informatics.www1.artemis.native_app.feature.calendar.service.CalendarService
import de.tum.informatics.www1.artemis.native_app.feature.calendar.service.impl.CalendarServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetSessionCleanup
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetSessionObserver
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetStore
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgets
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetsImpl
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.calendarWidgetDataStore
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetRefresher
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.RedrawCalendarWidgetWorker
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.RefreshCalendarWidgetWorker
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

private const val CALENDAR_WIDGET_DATA_STORE = "calendarWidgetDataStore"

val calendarModule = module {
    single<CalendarService> { CalendarServiceImpl(get()) }

    single<DataStore<Preferences>>(named(CALENDAR_WIDGET_DATA_STORE)) { androidContext().calendarWidgetDataStore }
    single { CalendarWidgetStore(get(named(CALENDAR_WIDGET_DATA_STORE))) }
    single { CalendarWidgetScheduler(androidContext()) }
    single<CalendarWidgets> { CalendarWidgetsImpl(androidContext(), get(), get()) }
    single { CalendarWidgetRefresher(get(), get(), get(), get()) }
    single { CalendarWidgetSessionObserver(get(), get(), get(), get()) }
    single(named("calendarWidgetSessionCleanup")) {
        CalendarWidgetSessionCleanup(get(), get())
    } bind SessionEndCleanup::class

    workerOf(::RefreshCalendarWidgetWorker)
    workerOf(::RedrawCalendarWidgetWorker)

    viewModel { (widgetId: Int) ->
        CalendarWidgetConfigurationViewModel(widgetId, get(), get(), get(), get(), get(), get())
    }
}
