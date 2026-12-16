package de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target

data class LectureTarget(
    val courseId: Long,
    val lectureId: Long
) : NotificationTarget
