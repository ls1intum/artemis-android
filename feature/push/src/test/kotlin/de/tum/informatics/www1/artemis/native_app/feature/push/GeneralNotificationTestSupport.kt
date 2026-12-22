package de.tum.informatics.www1.artemis.native_app.feature.push

import android.content.Context
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.GeneralNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking

internal const val TEST_RECEIVED_SCOPE = "38a96fd467312ec9"

/**
 * A communication notification manager that admits every general notification, for tests of how they look.
 */
internal fun admittingCommunicationNotificationManager(): CommunicationNotificationManager = mockk(relaxed = true) {
    coEvery { postUnderAdmittedScope(any(), any()) } answers {
        secondArg<() -> Unit>().invoke()
        true
    }
}

internal fun generalNotificationManager(
    context: Context,
    communicationNotificationManager: CommunicationNotificationManager = admittingCommunicationNotificationManager(),
    notificationImages: NotificationImages = NotificationImages { null }
) = GeneralNotificationManager(context, communicationNotificationManager, notificationImages)

internal fun GeneralNotificationManager.popBlocking(
    notification: ArtemisNotification<GeneralNotificationType>,
    receivedScope: String? = TEST_RECEIVED_SCOPE
) = runBlocking { popGeneralNotification(notification, receivedScope) }
