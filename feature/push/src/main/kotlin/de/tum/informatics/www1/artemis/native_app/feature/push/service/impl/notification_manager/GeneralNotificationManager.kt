package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.scale
import de.tum.informatics.www1.artemis.native_app.core.common.ArtemisNotificationChannel
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.datastore.ArtemisNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.ArtemisNotificationBuilder
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationPriorityClass
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.getNotificationPlaceholders
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.publicTitle
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.sortKey
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationTap
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.GeneralNotificationDismissReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ActiveNotificationsProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ConversationIcon
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.GeneralNotificationExpiry
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.GeneralNotificationTapToken
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.PICTURE_WAIT
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.awaitShown
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.isShown
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.joinAtMost
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.toCircleShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.time.Clock

internal class GeneralNotificationManager(
    private val context: Context,
    private val sessionGate: SessionGate,
    private val notificationImages: NotificationImages,
    private val activeNotifications: ActiveNotificationsProvider = ActiveNotificationsProvider.system(context)
) : BaseNotificationManager {

    private companion object {
        const val TAG = "GeneralNotificationManager"

        const val MAX_ICONS = 8

        /** Large enough for the icon of a notification, so that the kept icons need little memory. */
        const val MAX_ICON_SIZE_PX = 256
    }

    /**
     * Loads the icons of courses, which must not be bound to the handling of a push.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * The last icons of courses, so that the next notification of a course shows its icon right away.
     */
    private val courseIcons = LruCache<CourseIconKey, Bitmap>(MAX_ICONS)

    private data class CourseIconKey(val token: SessionToken, val url: String)

    /**
     * Pop a notification based on the decrypted payload received from the server, only while the session of [token]
     * is current. It is posted right away, an icon of the course that is not loaded yet is added silently afterwards.
     */
    suspend fun popGeneralNotification(
        token: SessionToken,
        artemisNotification: ArtemisNotification<GeneralNotificationType>
    ) {
        val notificationType = artemisNotification.courseNotificationDTO.notificationType as? GeneralNotificationType
        if (notificationType == null) {
            // A general notification type this app version does not know, e.g. one introduced by a newer server.
            sessionGate.commitIfCurrent(token) {
                popNotification(
                    context,
                    buildUnknownNotification(context),
                    ArtemisNotificationManager.getNextNotificationId(context)
                )
            }
            return
        }

        val placeholders = artemisNotification.getNotificationPlaceholders()
        val courseId = artemisNotification.courseNotificationDTO.courseId
        val courseTitle = artemisNotification.courseNotificationDTO.parameters.courseTitle
            ?.takeIf { title -> courseId > 0L && title.isNotBlank() }

        val iconKey = artemisNotification.courseNotificationDTO.parameters.courseIconUrl
            ?.takeIf { url -> url.isNotBlank() }
            ?.let { url -> CourseIconKey(token, url) }
        val knownIcon = iconKey?.let(courseIcons::get)

        val notificationContent = ArtemisNotificationBuilder.generateNotificationContent(
            context,
            notificationType,
            placeholders
        )

        // Known before the notification is built, its intents name it.
        val notificationId = ArtemisNotificationManager.getNextNotificationId(context)
        val isInCourseGroup = courseTitle != null
        val tapToken = GeneralNotificationTapToken.of(context, courseId, notificationId)
        val postedAt = System.currentTimeMillis()

        // The time that is left, computed right before each post. A later change of the due date does not move it, the
        // next notification about the exercise has its own.
        fun timeoutMillis(): Long? = GeneralNotificationExpiry.timeoutMillis(
            type = notificationType,
            dueDate = artemisNotification.courseNotificationDTO.parameters.dueDate,
            now = Clock.System.now()
        )

        fun buildNotification(courseIcon: Bitmap?, timeoutMillis: Long?, isUpdate: Boolean): Notification = NotificationCompat
            .Builder(context, ArtemisNotificationChannel.MiscNotificationChannel.id)
            .apply {
                setWhen(postedAt)
                setSilent(isUpdate)
                setContentTitle(notificationContent.title)
                setContentText(notificationContent.body)

                // The whole text when expanded, the collapsed notification shows its first line.
                setStyle(NotificationCompat.BigTextStyle().bigText(notificationContent.body))
                // The icon of the course, the app icon if the course has none or it could not be loaded.
                setLargeIcon(
                    courseIcon?.let(IconCompat::createWithBitmap)?.toIcon(context) ?: ConversationIcon.appIcon(context).toIcon(context)
                )

                setSmallIcon(R.drawable.push_notification_icon)

                // A lock screen that hides sensitive content shows only the kind of the notification, e.g. "Exercise
                // Released", not which exercise or course, see publicTitle.
                setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                setPublicVersion(
                    NotificationCompat.Builder(context, ArtemisNotificationChannel.MiscNotificationChannel.id)
                        .setSmallIcon(R.drawable.push_notification_icon)
                        .setContentTitle(context.getString(notificationType.publicTitle))
                        .build()
                )
                setContentIntent(
                    NotificationTargetManager.buildOnClickIntent(context, token, artemisNotification) {
                        if (isInCourseGroup) CommunicationNotificationTap.putGeneral(this, token, courseId, notificationId, tapToken, action = "open")
                    }
                )
                if (courseId > 0L && !NotificationTargetManager.opensCourse(artemisNotification)) {
                    addAction(
                        NotificationCompat.Action.Builder(
                            R.drawable.push_notification_icon,
                            context.getString(R.string.push_notification_action_open_course),
                            NotificationTargetManager.getCourseContentIntent(context, courseId) {
                                // Tells the app which notification to remove, the action does not remove it.
                                CommunicationNotificationTap.putGeneral(this, token, courseId, notificationId, tapToken, action = "course")
                            }
                        ).build()
                    )
                }
                addAction(
                    NotificationCompat.Action.Builder(
                        R.drawable.baseline_mark_chat_read_24,
                        context.getString(R.string.push_notification_action_mark_as_read),
                        GeneralNotificationDismissReceiver.buildPendingIntent(
                            context,
                            token,
                            courseId,
                            notificationId,
                            GeneralNotificationDismissReceiver.ACTION_MARK_AS_READ
                        )
                    )
                        .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
                        .setShowsUserInterface(false)
                        .build()
                )
                // Also sent when the notification expires, see setTimeoutAfter.
                setDeleteIntent(
                    GeneralNotificationDismissReceiver.buildPendingIntent(
                        context,
                        token,
                        courseId,
                        notificationId,
                        GeneralNotificationDismissReceiver.ACTION_DISMISSED
                    )
                )
                timeoutMillis?.let(::setTimeoutAfter)
                setAutoCancel(true)

                // In the group of its course, below the conversations. Without a course title there is no summary to
                // name the group, the notification then stands on its own.
                if (courseTitle != null) {
                    setGroup(CommunicationNotificationSummary.groupKey(courseId))
                    setSortKey(NotificationPriorityClass.OTHER.sortKey)
                }
            }
            .build()

        var expires = false
        val isPosted = sessionGate.commitIfCurrent(token) {
            val timeoutMillis = timeoutMillis()
            expires = timeoutMillis != null
            val notification = buildNotification(knownIcon, timeoutMillis, isUpdate = false)
            CommunicationNotificationSummary.forgetRemoval(notificationId)
            if (courseTitle == null) {
                popNotification(context, notification, notificationId)
            } else {
                CommunicationNotificationSummary.withGroupLock {
                    popNotification(context, notification, notificationId)
                    CommunicationNotificationSummary.reconcile(
                        context = context,
                        token = token,
                        courseId = courseId,
                        activeNotifications = activeNotifications,
                        courseTitle = courseTitle,
                        posted = notificationId to notification
                    )
                }
            }
            true
        } ?: false

        if (!isPosted || iconKey == null || knownIcon != null) return
        scope.launch {
            showCourseIcon(iconKey, notificationId) { courseIcon ->
                val timeoutMillis = timeoutMillis()
                // Expired by now, an update without a timeout would stay.
                if (expires && timeoutMillis == null) null else buildNotification(courseIcon, timeoutMillis, isUpdate = true)
            }
        }.joinAtMost(PICTURE_WAIT)
    }

    /**
     * Loads the icon of the course and updates the notification with it, unless it was dismissed in the meantime.
     */
    private suspend fun showCourseIcon(key: CourseIconKey, notificationId: Int, buildNotification: (Bitmap) -> Notification?) {
        try {
            val courseIcon = notificationImages.load(key.token, key.url)?.scaleDown()?.toCircleShape() ?: return
            // The icons of an ended session are of no use anymore.
            courseIcons.snapshot().keys.filter { it.token != key.token }.forEach(courseIcons::remove)
            courseIcons.put(key, courseIcon)
            if (!activeNotifications.awaitShown(notificationId)) return
            sessionGate.commitIfCurrent(key.token) {
                CommunicationNotificationSummary.withGroupLock {
                    // The system may still list a notification that was marked as read a moment ago.
                    val isShown = activeNotifications.isShown(notificationId) && !CommunicationNotificationSummary.isRemoved(notificationId)
                    if (isShown) {
                        buildNotification(courseIcon)?.let { popNotification(context, it, notificationId) }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The notification keeps the app icon.
            Log.e(TAG, "Could not show the icon of the course", e)
        }
    }

    private fun Bitmap.scaleDown(): Bitmap {
        val longestSide = maxOf(width, height)
        if (longestSide <= MAX_ICON_SIZE_PX) return this
        val factor = MAX_ICON_SIZE_PX.toFloat() / longestSide
        return scale((width * factor).toInt().coerceAtLeast(1), (height * factor).toInt().coerceAtLeast(1))
    }
}
