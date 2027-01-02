package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import android.content.Context
import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.common.CurrentActivityListener
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContextReporter
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisiblePostList
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleStandalonePostDetails
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.getNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.NotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationHandler
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class PushNotificationHandlerImpl(
    private val context: Context,
    private val notificationManager: NotificationManager
) : PushNotificationHandler {

    companion object {
        private const val TAG = "PushNotificationHandlerImpl"

        private val notificationJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        /// The push body versions this app understands, declared in `Constants.PUSH_NOTIFICATION_VERSION` on the
        /// server.
        ///
        /// Version 1 carries the values as the flat `parameters` map. Version 2 carries the typed `payload` instead,
        /// which `CourseNotificationDTO` already reads, and the server raises it once
        /// `artemis.compatible-versions.android.min` rules out the app versions that only accept 1.
        ///
        /// A set rather than a single value on purpose. This used to compare for equality, which made the server's
        /// version field useless as a compatibility signal: any raise silently dropped every notification on every
        /// installed app, so the server could never raise it without a lockstep release. Accepting the versions we can
        /// actually decode is what lets the server move on its own.
        private val SUPPORTED_PUSH_NOTIFICATION_VERSIONS = setOf(1, 2)

        internal fun isNotificationContextInVisibleMetisContexts(
            notification: ArtemisNotification<out NotificationType>,
            visibleMetisContexts: List<VisibleMetisContext>
        ): Boolean {
            val notificationType = notification.getNotificationType()
            if (notificationType !is CommunicationNotificationType) return false

            val metisTarget = NotificationTargetManager.getCommunicationNotificationTarget(
                courseNotificationDTO = notification.courseNotificationDTO
            )

            val kind = PushCommunicationKey.kindOf(notification.courseNotificationDTO)
            val visibleMetisContext = if (kind == PushCommunicationKind.THREAD) {
                VisibleStandalonePostDetails(
                    metisContext = metisTarget.metisContext,
                    postId = metisTarget.postId
                )
            } else {
                VisiblePostList(metisContext = metisTarget.metisContext)
            }

            return visibleMetisContext in visibleMetisContexts
        }
    }

    override fun handleServerPushNotification(token: SessionToken, payload: String) {
        if (!validatePushNotificationVersion(payload)) return

        val notification = decodeNotification(payload) ?: return

        if (isNotificationContextAlreadyObservedByUser(notification)) {
            Log.d(TAG, "Notification context is already observed by user -> discarding")
            return
        }

        runBlocking {
            notificationManager.popNotification(
                context = context,
                token = token,
                artemisNotification = notification
            )
        }
    }

    private fun validatePushNotificationVersion(payload: String): Boolean {
        val version: PushNotificationVersion? = try {
            notificationJson.decodeFromString(payload)
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

        when {
            version == null -> {
                Log.d(
                    TAG,
                    "Received push notification does not have a version we could read -> discarding"
                )
                return false
            }

            version.version !in SUPPORTED_PUSH_NOTIFICATION_VERSIONS -> {
                Log.d(
                    TAG,
                    "Received push notification has version ${version.version}, but we only support $SUPPORTED_PUSH_NOTIFICATION_VERSIONS -> discarding"
                )
                return false
            }
        }
        return true
    }

    private fun decodeNotification(payload: String): ArtemisNotification<NotificationType>? {
        return try {
            notificationJson.decodeFromString(payload)
        } catch (e: SerializationException) {
            Log.d(TAG, "Cannot decode push notification -> discarding", e)
            return null
        } catch (e: IllegalArgumentException) {
            Log.d(TAG, "Cannot decode push notification -> discarding", e)
            return null
        }
    }

    private fun isNotificationContextAlreadyObservedByUser(notification: ArtemisNotification<NotificationType>): Boolean {
        val currentActivity = (context as? CurrentActivityListener)?.currentActivity?.value ?: return false

        val visibleMetisContexts: List<VisibleMetisContext> =
            (currentActivity as? VisibleMetisContextReporter)?.visibleMetisContexts?.value ?: return false

        return isNotificationContextInVisibleMetisContexts(notification, visibleMetisContexts)
    }


    @Serializable
    private data class PushNotificationVersion(val version: Int)
}
