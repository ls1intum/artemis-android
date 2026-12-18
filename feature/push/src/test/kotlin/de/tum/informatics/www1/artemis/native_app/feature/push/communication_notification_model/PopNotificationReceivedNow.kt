package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager

/**
 * Pops the push as if it was received right now, as the messaging service does when a push arrives.
 */
internal suspend fun CommunicationNotificationManager.popNotification(
    artemisNotification: ArtemisNotification<CommunicationNotificationType>
) = popNotification(artemisNotification, receptionScope())
