package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications

import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.service.CourseNotificationListService
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.service.CourseNotificationSettingsService
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.service.impl.CourseNotificationListServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.service.impl.CourseNotificationSettingsServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.CourseNotificationListViewModel
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.settings.CourseNotificationSettingsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val courseNotificationsModule = module {
    single<CourseNotificationSettingsService> { CourseNotificationSettingsServiceImpl(get(), get()) }
    single<CourseNotificationListService> {
        CourseNotificationListServiceImpl(get(), get(), get<JsonProvider>().applicationJsonConfiguration)
    }

    viewModel { (courseId: Long) ->
        CourseNotificationSettingsViewModel(
            courseId = courseId,
            courseNotificationSettingsService = get(),
            networkStatusProvider = get()
        )
    }

    viewModel { (courseId: Long) ->
        CourseNotificationListViewModel(
            courseId = courseId,
            courseNotificationListService = get(),
            networkStatusProvider = get(),
            serverConfigurationService = get(),
            accountService = get(),
            pushNotificationConfigurationService = get()
        )
    }
}
