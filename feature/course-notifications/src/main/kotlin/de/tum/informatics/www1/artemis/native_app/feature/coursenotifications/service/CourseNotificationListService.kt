package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.service

import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.LoggedInBasedService
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO

interface CourseNotificationListService : LoggedInBasedService {

    /**
     * Get the latest notifications of the course, newest first.
     */
    suspend fun getCourseNotifications(courseId: Long): NetworkResponse<List<CourseNotificationDTO>>
}
