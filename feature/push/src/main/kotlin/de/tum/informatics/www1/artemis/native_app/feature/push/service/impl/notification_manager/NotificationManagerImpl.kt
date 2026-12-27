package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import de.tum.informatics.www1.artemis.native_app.core.common.ArtemisNotificationChannel
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.datastore.ArtemisNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.UnknownArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.NotificationManager

/**
 * Notification manager that delegates handling the actual push notifications to [GeneralNotificationManager] and [CommunicationNotificationManager]
 */
internal class NotificationManagerImpl(
    private val generalNotificationManager: GeneralNotificationManager,
    private val communicationNotificationManager: CommunicationNotificationManager,
    private val sessionGate: SessionGate
) : NotificationManager, BaseNotificationManager {

    @Suppress("UNCHECKED_CAST")
    override suspend fun popNotification(
        context: Context,
        token: SessionToken,
        artemisNotification: ArtemisNotification<*>
    ) {
        when (artemisNotification) {
            is GeneralArtemisNotification -> {
                generalNotificationManager.popGeneralNotification(
                    token = token,
                    artemisNotification = artemisNotification
                )
            }

            is CommunicationArtemisNotification -> {
                communicationNotificationManager.popNotification(
                    token = token,
                    artemisNotification = artemisNotification as ArtemisNotification<CommunicationNotificationType>
                )
            }

            is UnknownArtemisNotification -> {
                // pop unknown notification
                val notification = buildUnknownNotification(context)
                sessionGate.commitIfCurrent(token) {
                    popNotification(context, notification, ArtemisNotificationManager.getNextNotificationId(context))
                }
            }
        }
    }
}

/**
 * The notification shown for a push the app cannot process, e.g. a notification type introduced by a newer server.
 */
internal fun buildUnknownNotification(context: Context): Notification =
    NotificationCompat.Builder(
        context,
        ArtemisNotificationChannel.MiscNotificationChannel.id
    )
        .setContentTitle(context.getString(R.string.push_notification_unknown_title))
        .setContentText(context.getString(R.string.push_notification_unknown_body))
        .setSmallIcon(R.drawable.push_notification_icon)
        .build()
