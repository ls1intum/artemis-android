package de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target

data class IrisChatTarget(
    val courseId: Long,
    val sessionId: Long
) : NotificationTarget
