package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat
import androidx.room.withTransaction
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import coil3.toBitmap
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ArtemisNotificationManager
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.humanReadableName
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationMessageEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationNotificationConversationType
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ChannelManagementNotificationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationPriorityClass
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.priorityClass
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationTap
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.DeleteNotificationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mark_as_read.MarkAsReadReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute.MuteConversationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.reply.ReplyReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.save.SaveMessageReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ActiveNotificationsProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationText
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationViews
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationChannel
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.priorityClassOfChannel
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.toCircleShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Instant

private const val TAG = "CommunicationNotificationManagerImpl"

/**
 * Only the latest messages of a communication are shown, MessagingStyle does not display more of them.
 */
private const val MAX_SHOWN_MESSAGES = 25

/**
 * Handles communication notifications and pops them as communication style push notifications.
 * Uses a database to store previously sent notification.
 */
internal class CommunicationNotificationManagerImpl(
    private val context: Context,
    private val dbProvider: PushCommunicationDatabaseProvider,
    private val artemisImageProvider: ArtemisImageProvider,
    private val accountDataService: AccountDataService,
    /**
     * The notifications that are really shown, the stored communications can outlive them.
     */
    private val activeNotifications: ActiveNotificationsProvider = ActiveNotificationsProvider.system(context),
    /**
     * Runs work that must not be bound to its caller, see [onNotificationTapped].
     */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : CommunicationNotificationManager, BaseNotificationManager {

    private val markwon by lazy { CommunicationNotificationText.createPlainTextMarkwon(context) }

    /**
     * Serializes all changes to the stored communications and their notifications, so that a notification is never
     * posted for a communication that is being deleted at the same time.
     */
    private val mutex = Mutex()

    /**
     * The priority class of the latest push of each stored communication, guarded by [mutex]. Silent updates use it,
     * because the stored type is the one of the first push and the shown notification can lag behind: a newer push may
     * not be shown yet, and the system applies a posted notification asynchronously. It is lost when the process ends.
     */
    private val latestPriorityClasses = mutableMapOf<PushCommunicationKey, NotificationPriorityClass>()

    /**
     * The ids of the posts and replies stored as messages of each communication, guarded by [mutex]. The server can
     * send two pushes for one post, e.g. an announcement that mentions the user. Kept in memory, so after a restart of
     * the process between the two pushes the second one adds the message again.
     */
    private val storedMessageIds = mutableMapOf<PushCommunicationKey, MutableSet<Long>>()

    val mutableFlags: Int
        get() = if (Build.VERSION.SDK_INT >= 31) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else PendingIntent.FLAG_UPDATE_CURRENT

    override suspend fun popNotification(
        artemisNotification: ArtemisNotification<CommunicationNotificationType>
    ) {
        val courseNotificationDTO = artemisNotification.courseNotificationDTO
        val pop = mutex.withLock {
            val key = PushCommunicationKey.from(courseNotificationDTO)
            val messageId = key?.messageIdOf(courseNotificationDTO)
            if (key != null && messageId != null && messageId in storedMessageIds[key].orEmpty()) {
                return@withLock raisePriorityClassLocked(key, courseNotificationDTO)
            }

            val stored = dbProvider.database.withTransaction {
                val key = dbProvider.pushCommunicationDao.insertNotification(
                    artemisNotification = artemisNotification,
                    generateNotificationId = {
                        ArtemisNotificationManager.getNextNotificationId(context)
                    },
                    isPostFromAppUser = { content ->
                        content.authorId == getClientId().toString()
                    }
                ) ?: return@withTransaction null

                val communication = dbProvider.pushCommunicationDao.getCommunication(key.kind, key.id)

                val messages = dbProvider.pushCommunicationDao.getCommunicationMessages(key.kind, key.id)

                communication to messages
            } ?: return@withLock null
            storeAnnouncementTypeLocked(stored.first, courseNotificationDTO)

            // The coalesced conversation type is the same for all posts of a conversation, the type is the one of this push.
            val priorityClass = courseNotificationDTO.notificationType.priorityClass(stored.first.conversationType)
            latestPriorityClasses[stored.first.key] = priorityClass
            if (messageId != null) storedMessageIds.getOrPut(stored.first.key) { mutableSetOf() }.add(messageId)
            PendingPop(stored.first, stored.second, silent = false)
        }

        // The notification was skipped, e.g. because it could not be parsed or was created by the app user.
        // Skipping it also keeps an earlier notification from being popped again by the app user's own post.
        // A second push for a stored message is skipped unless it raises the class.
        if (pop == null) return

        if (pop.messages.isEmpty()) return
        popCommunicationNotification(pop.communication, pop.messages, pop.silent)
    }

    /**
     * A second push for a stored message adds no message and does not alert again. If one post falls into two classes,
     * the higher one wins, so the notification is only posted again, silently, if this push raises the class or turns
     * the conversation into an announcement channel.
     */
    private suspend fun raisePriorityClassLocked(
        key: PushCommunicationKey,
        courseNotificationDTO: CourseNotificationDTO
    ): PendingPop? {
        val (communication, messages) = readCommunication(key) ?: return null
        val isRevealedAnnouncement = storeAnnouncementTypeLocked(communication, courseNotificationDTO)

        val pushClass = courseNotificationDTO.notificationType.priorityClass(communication.conversationType)
        val latestClass = latestPriorityClasses[key] ?: pushClass
        // The classes are declared in rank order, the higher class is the smaller one.
        val higherClass = minOf(latestClass, pushClass)
        latestPriorityClasses[key] = higherClass
        if (higherClass == latestClass && !isRevealedAnnouncement) return null
        return PendingPop(communication, messages, silent = true)
    }

    /**
     * Only an announcement channel receives announcement pushes, and the stored type is the one of the first push, e.g.
     * a mention. The announcement type is stored so that the conversation offers no reply, see
     * [PushCommunicationEntity.supportsReply]. It is never downgraded.
     * @return true if the stored type was changed.
     */
    private suspend fun storeAnnouncementTypeLocked(
        communication: PushCommunicationEntity,
        courseNotificationDTO: CourseNotificationDTO
    ): Boolean {
        val announcementType = StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION
        val isRevealedAnnouncement = communication.kind == PushCommunicationKind.CONVERSATION &&
                courseNotificationDTO.notificationType == announcementType &&
                communication.notificationType != announcementType
        if (isRevealedAnnouncement) {
            dbProvider.pushCommunicationDao.updateNotificationType(
                communication.kind,
                communication.parentId,
                announcementType.toString()
            )
        }
        return isRevealedAnnouncement
    }

    /**
     * A notification to post after the mutex is released.
     */
    private class PendingPop(
        val communication: PushCommunicationEntity,
        val messages: List<CommunicationMessageEntity>,
        val silent: Boolean
    )

    private suspend fun getClientId(): Long? {
        val accountData = accountDataService.getCachedAccountData()
        return accountData?.id
    }

    override suspend fun hasCommunication(key: PushCommunicationKey, notificationId: Int): Boolean {
        val communication = dbProvider.pushCommunicationDao.findCommunication(key.kind, key.id)
        return communication?.notificationId == notificationId
    }

    override suspend fun addSelfMessage(
        key: PushCommunicationKey,
        notificationId: Int,
        authorId: String,
        authorName: String,
        authorImageUrl: String?,
        body: String,
        date: Instant
    ) {
        val stored = mutex.withLock {
            val isAdded = dbProvider.pushCommunicationDao.insertSelfMessage(
                key = key,
                notificationId = notificationId,
                authorId = authorId,
                authorName = authorName,
                authorImageUrl = authorImageUrl,
                body = body,
                date = date
            )
            if (isAdded) readCommunication(key) else null
        }

        if (stored != null) {
            popCommunicationNotification(stored.first, stored.second, silent = true)
        }
    }

    override suspend fun repopNotification(key: PushCommunicationKey) {
        val stored = mutex.withLock { readCommunication(key) } ?: return
        popCommunicationNotification(stored.first, stored.second, silent = true)
    }

    /**
     * Every post, also a build that was prepared before a newer push or a raised class, uses the class of the latest
     * push. After a restart of the process it is not known anymore, then the channel of the shown notification is kept,
     * and if it is not shown anymore, the channel follows the stored type, which is the type of the first push. Must be
     * called while holding [mutex].
     */
    private fun priorityClassLocked(communication: PushCommunicationEntity): NotificationPriorityClass {
        latestPriorityClasses[communication.key]?.let { latest -> return latest }

        val shown = activeNotifications.activeNotifications().firstOrNull { shown ->
            shown.tag == null && shown.id == communication.notificationId
        }
        return priorityClassOfChannel(shown?.notification?.channelId)
            ?: communication.notificationType.priorityClass(communication.conversationType)
    }

    private suspend fun readCommunication(key: PushCommunicationKey): Pair<PushCommunicationEntity, List<CommunicationMessageEntity>>? =
        dbProvider.database.withTransaction {
            val communication = dbProvider.pushCommunicationDao.findCommunication(key.kind, key.id)
                ?: return@withTransaction null

            val messages = dbProvider.pushCommunicationDao.getCommunicationMessages(key.kind, key.id)

            communication to messages
        }

    /**
     * The messaging style is prepared without holding the mutex, because loading the profile images can take long and
     * actions of other notifications must not wait for it. The final build, from the communication as it is stored
     * now, and the resolution of the channel happen while holding the mutex, so that the post reflects the latest push
     * and the latest stored type. The notification is only posted if the communication still has exactly these
     * messages: a deleted communication must not reappear, a newer message posts its own notification.
     */
    private suspend fun popCommunicationNotification(
        communication: PushCommunicationEntity,
        messages: List<CommunicationMessageEntity>,
        silent: Boolean = false
    ) {
        val userId = accountDataService.getCachedAccountData()?.id?.toString()
        // The views show the latest message of someone else, an own reply does not replace it.
        val shownMessage = messages.lastOrNull { it.authorId != userId } ?: messages.lastOrNull()
        val images = loadSenderImages(messages.takeLast(MAX_SHOWN_MESSAGES) + listOfNotNull(shownMessage), userId)
        val style = buildMessagingStyle(communication, messages, images)
        val shown = shownMessage?.let { message ->
            ShownMessage(
                message = message,
                image = images[message.authorId] ?: CommunicationNotificationViews.badgedImage(context, null)
            )
        }

        mutex.withLock {
            val current = readCommunication(communication.key)
            val isUnchanged = current != null &&
                    current.first.notificationId == communication.notificationId &&
                    current.second.lastOrNull()?.id == messages.lastOrNull()?.id
            if (isUnchanged) {
                val latest = current.first
                val notification = buildCommunicationNotification(latest, style, silent, priorityClassLocked(latest), shown)
                popNotification(context, notification, communication.notificationId)
                val courseId = communication.target.courseId
                if (courseId > 0L) {
                    CommunicationNotificationSummary.show(context, courseId, communication.courseTitle)
                }
            }
        }
    }

    /**
     * The message the custom views show, with its sender's image.
     */
    private class ShownMessage(val message: CommunicationMessageEntity, val image: Bitmap)

    private fun buildCommunicationNotification(
        communication: PushCommunicationEntity,
        style: NotificationCompat.MessagingStyle,
        silent: Boolean,
        priorityClass: NotificationPriorityClass,
        shown: ShownMessage?
    ): Notification {
        val contentIntent = NotificationTargetManager.getMetisContentIntent(
            context = context,
            notificationTarget = communication.target
        ) {
            CommunicationNotificationTap.putCommunication(this, communication.key, communication.notificationId)
        }

        // There is nothing to reply to, mark as read or mute when being added to or removed from a conversation.
        val hasActions = !ChannelManagementNotificationKey.isChannelManagement(communication.notificationType)
        // Announcements cannot be answered with a new top-level message, see PushCommunicationEntity.supportsReply.
        val replyAction = if (hasActions && communication.supportsReply) {
            buildDirectReplyAction(
                context = context,
                communication = communication,
                notificationId = communication.notificationId
            )
        } else null
        val markAsReadAction = if (hasActions) buildMarkAsReadAction(context = context, communication = communication) else null
        val muteAction = if (hasActions) buildMuteAction(context = context, communication = communication) else null
        // Messages stored before the post id was stored, and messages written in the app, cannot be saved.
        val savedPostId = shown?.message?.postId
        val saveAction = if (hasActions && savedPostId != null) {
            buildSaveAction(context = context, communication = communication, postId = savedPostId)
        } else null

        return NotificationCompat.Builder(context, priorityClass.notificationChannel.id)
            .setStyle(style)
            .apply {
                // Android 12 decorates custom views with the header and the colours of a notification, older versions
                // show them undecorated. There the messaging style is shown without custom views.
                if (shown != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val content = CommunicationNotificationViews.Content(
                        sender = shown.message.authorName,
                        date = shown.message.date,
                        conversation = CommunicationNotificationText.conversationTitle(context, communication),
                        text = getChannelManagementText(communication)
                            ?: CommunicationNotificationText.toPlainText(shown.message.text, markwon),
                        image = shown.image,
                        // A custom view cannot take text input, its reply opens the conversation instead.
                        reply = if (replyAction != null) contentIntent else null,
                        markAsRead = markAsReadAction?.actionIntent,
                        mute = muteAction?.actionIntent,
                        save = saveAction?.actionIntent
                    )
                    val collapsed = CommunicationNotificationViews.collapsed(context, content)
                    setCustomContentView(collapsed)
                    setCustomHeadsUpContentView(collapsed)
                    setCustomBigContentView(CommunicationNotificationViews.expanded(context, content))
                }
                // Read by accessibility services when the notification arrives.
                if (shown != null) {
                    val text = getChannelManagementText(communication)
                        ?: CommunicationNotificationText.toPlainText(shown.message.text, markwon)
                    setTicker("${shown.message.authorName}: $text")
                }
            }
            .setSmallIcon(R.drawable.push_notification_icon)
            .setAutoCancel(true)
            .setSilent(silent)
            .setContentIntent(contentIntent)
            .apply {
                val courseId = communication.target.courseId
                if (courseId > 0L) setGroup(CommunicationNotificationSummary.groupKey(courseId))
            }
            .setDeleteIntent(
                constructDeletionIntent(
                    context = context,
                    communication = communication
                )
            )
            .apply {
                // The system actions stay for watches and cars, which show them instead of the custom views. The order
                // follows iOS. Android 11 shows only the first three, so muting, which the app also offers, gives way.
                replyAction?.let(::addAction)
                markAsReadAction?.let(::addAction)
                saveAction?.let(::addAction)
                muteAction?.let(::addAction)
            }
            .build()
    }


    override suspend fun deleteCommunication(key: PushCommunicationKey, notificationId: Int?) = mutex.withLock {
        val communication = dbProvider.pushCommunicationDao.findCommunication(key.kind, key.id) ?: return@withLock
        // The communication was deleted and created again in the meantime, the new notification is kept.
        if (notificationId != null && communication.notificationId != notificationId) return@withLock

        deleteCommunicationsLocked(listOf(communication))
    }

    override suspend fun deleteConversationCommunications(courseId: Long, conversationId: Long) = mutex.withLock {
        deleteConversationCommunicationsLocked(courseId, conversationId)
    }

    override suspend fun deleteConversationCommunicationsOf(key: PushCommunicationKey, notificationId: Int): Boolean =
        mutex.withLock {
            val communication = dbProvider.pushCommunicationDao.findCommunication(key.kind, key.id)
            // The notification was cleared or replaced in the meantime, its action is outdated.
            if (communication?.notificationId != notificationId) return@withLock false

            val target = communication.target
            deleteConversationCommunicationsLocked(target.courseId, target.conversationId)
            true
        }

    private suspend fun deleteConversationCommunicationsLocked(courseId: Long, conversationId: Long) {
        val communications = dbProvider.pushCommunicationDao.getCommunications().filter { communication ->
            val target = communication.target
            target.courseId == courseId && target.conversationId == conversationId
        }
        deleteCommunicationsLocked(communications)
    }

    override suspend fun deleteCourseCommunications(courseId: Long) = mutex.withLock {
        // Only what the system removed with the summary is deleted. A notification that is shown again, e.g. because
        // a message arrived between the tap and this cleanup, belongs to a newer message and is kept.
        val shownIds = shownNotificationIds()
        val communications = dbProvider.pushCommunicationDao.getCommunications().filter { communication ->
            communication.target.courseId == courseId && communication.notificationId !in shownIds
        }
        deleteCommunicationsLocked(communications)
        // Also when nothing is stored for the course anymore, the dismissed summary must not stay.
        cancelSummaryIfEmpty(courseId, cancelledIds = emptySet())
    }

    override fun onNotificationTapped(tap: CommunicationNotificationTap.Tap) {
        scope.launch {
            when (tap) {
                is CommunicationNotificationTap.Tap.Communication -> deleteCommunication(tap.key, tap.notificationId)
                is CommunicationNotificationTap.Tap.Course -> deleteCourseCommunications(tap.courseId)
            }
        }
    }

    /**
     * Deletes the communications, clears their notifications and the summaries of courses without notifications.
     */
    private suspend fun deleteCommunicationsLocked(communications: List<PushCommunicationEntity>) {
        if (communications.isEmpty()) return

        dbProvider.database.withTransaction {
            communications.forEach { communication ->
                dbProvider.pushCommunicationDao.deleteCommunication(communication.kind, communication.parentId)
            }
        }
        communications.forEach { communication ->
            latestPriorityClasses.remove(communication.key)
            storedMessageIds.remove(communication.key)
        }

        val notificationManager = NotificationManagerCompat.from(context)
        communications.forEach { communication ->
            notificationManager.cancel(communication.notificationId)
        }

        val cancelledIds = communications.map { it.notificationId }.toSet()
        communications
            .map { it.target.courseId }
            .filter { courseId -> courseId > 0L }
            .toSet()
            .forEach { courseId -> cancelSummaryIfEmpty(courseId, cancelledIds) }
    }

    /**
     * The ids of the notifications of communications that are shown, the summaries use a tag.
     */
    private fun shownNotificationIds(): Set<Int> = activeNotifications.activeNotifications()
        .filter { it.tag == null }
        .map { it.id }
        .toSet()

    /**
     * Cancels the summary if no notification of the course is shown anymore, regardless of what is stored: stored
     * communications can outlive their notifications and must not keep a summary without notifications.
     * [cancelledIds] were just cancelled and are ignored, the system may still list them for a moment.
     */
    private fun cancelSummaryIfEmpty(courseId: Long, cancelledIds: Set<Int>) {
        if (courseId <= 0L) return
        val groupKey = CommunicationNotificationSummary.groupKey(courseId)
        val hasShownChild = activeNotifications.activeNotifications().any { shown ->
            shown.tag == null &&
                    shown.id !in cancelledIds &&
                    shown.notification.group == groupKey &&
                    shown.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
        }
        if (!hasShownChild) CommunicationNotificationSummary.cancel(context, courseId)
    }

    private fun buildMessagingStyle(
        communication: PushCommunicationEntity,
        messages: List<CommunicationMessageEntity>,
        images: Map<String, Bitmap>
    ): NotificationCompat.MessagingStyle = runBlocking {
        // The user of the style is the user of the app, messages they sent themselves are shown as theirs.
        val account = accountDataService.getCachedAccountData()
        val userId = account?.id?.toString()
        val userName = account?.humanReadableName?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.push_notification_messaging_user_fallback_name)
        val user = Person.Builder()
            .setKey(userId)
            .setName(userName)
            .build()

        val style = NotificationCompat.MessagingStyle(user)
        // Only the latest messages are shown, the others do not need to be prepared.
        messages.takeLast(MAX_SHOWN_MESSAGES).forEach { message ->
            // A message without a sender is a message of the user.
            val sender: Person? = if (userId != null && message.authorId == userId) {
                null
            } else {
                Person.Builder()
                    // The same image as in the custom views, the one line rows of a collapsed group show it.
                    .setIcon(images[message.authorId]?.let(IconCompat::createWithBitmap))
                    .setName(message.authorName)
                    .build()
            }

            style.addMessage(
                NotificationCompat.MessagingStyle.Message(
                    getChannelManagementText(communication)
                        ?: CommunicationNotificationText.toPlainText(message.text, markwon),
                    message.date.toEpochMilliseconds(),
                    sender
                )
            )
        }

        // The custom views show the conversation. Without a title and as a one to one style, the one line rows of a
        // collapsed group show the sender's name and the message, without a conversation title in front of them.
        style.isGroupConversation = false
        style.conversationTitle = ""

        return@runBlocking style
    }

    /**
     * The badged image of each sender of [messages] except the user, loaded once per sender.
     */
    private suspend fun loadSenderImages(
        messages: List<CommunicationMessageEntity>,
        userId: String?
    ): Map<String, Bitmap> = withContext(Dispatchers.IO) {
        // The latest message of a sender has their current image.
        messages
            .filter { message -> message.authorId != userId }
            .asReversed()
            .distinctBy { message -> message.authorId }
            .associate { message ->
                message.authorId to CommunicationNotificationViews.badgedImage(context, getMessageIcon(message))
            }
    }

    /**
     * The texts of channel management notifications are resolved here, because their placeholders contain
     * no text and the parser has no access to the resources.
     */
    private fun getChannelManagementText(communication: PushCommunicationEntity): String? {
        val conversationName = communication.containerTitle.orEmpty()
        return when (communication.notificationType) {
            StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION ->
                context.getString(R.string.push_notification_text_added_to_conversation, conversationName)
            StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION ->
                context.getString(R.string.push_notification_text_removed_from_conversation, conversationName)
            StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION ->
                context.getString(R.string.push_notification_text_conversation_deleted, conversationName)
            else -> null
        }
    }

    private suspend fun getMessageIcon(message: CommunicationMessageEntity): IconCompat? {
        val result = artemisImageProvider.loadArtemisImage(
            context = context,
            imagePath = message.authorImageUrl ?: return null
        )

        when (result) {
            is SuccessResult -> {
                val bitmap = result.image.toBitmap()
                return IconCompat.createWithBitmap(bitmap.toCircleShape())
            }

            is ErrorResult -> {
                Log.e(TAG, "Error while loading notification profile image: ${result.throwable}")
                return null
            }

        }
    }


    private fun constructDeletionIntent(
        context: Context,
        communication: PushCommunicationEntity
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        communication.parentId.asRequestCode(),
        buildIntentFor<DeleteNotificationReceiver>(communication),
        PendingIntent.FLAG_IMMUTABLE
    )

    private fun buildDirectReplyAction(
        context: Context,
        communication: PushCommunicationEntity,
        notificationId: Int
    ): NotificationCompat.Action {
        val replyText = context.getString(R.string.push_notification_action_reply)
        val remoteInput = RemoteInput
            .Builder(ReplyReceiver.REPLY_INTENT_KEY)
            .setLabel(replyText)
            .build()

        val resultIntent = buildIntentFor<ReplyReceiver>(communication)
        val pendingIntent: PendingIntent =
            PendingIntent.getBroadcast(
                context,
                notificationId, // Set request code to notification id.
                resultIntent,
                mutableFlags
            )

        return NotificationCompat.Action.Builder(
            R.drawable.reply,
            replyText,
            pendingIntent
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .addRemoteInput(remoteInput)
            .build()
    }

    private fun buildMarkAsReadAction(
        context: Context,
        communication: PushCommunicationEntity,
    ): NotificationCompat.Action {
        val parentId = communication.parentId
        val resultIntent = buildIntentFor<MarkAsReadReceiver>(communication)
        val pendingIntent: PendingIntent =
            PendingIntent.getBroadcast(
                context,
                parentId.asRequestCode(),
                resultIntent,
                mutableFlags
            )

        return NotificationCompat.Action.Builder(
            R.drawable.baseline_mark_chat_read_24,
            context.getString(R.string.push_notification_action_mark_as_read),
            pendingIntent
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .build()
    }

    private fun buildMuteAction(
        context: Context,
        communication: PushCommunicationEntity,
    ): NotificationCompat.Action {
        val parentId = communication.parentId
        val resultIntent = buildIntentFor<MuteConversationReceiver>(communication)
        val pendingIntent: PendingIntent =
            PendingIntent.getBroadcast(
                context,
                parentId.asRequestCode(),
                resultIntent,
                mutableFlags
            )

        return NotificationCompat.Action.Builder(
            R.drawable.mute,
            context.getString(R.string.push_notification_action_mute),
            pendingIntent
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MUTE)
            .build()
    }

    /**
     * Saves the message that the notification shows. The post id is part of the identifier, so that the action of an
     * updated notification saves the message it shows.
     */
    private fun buildSaveAction(
        context: Context,
        communication: PushCommunicationEntity,
        postId: Long
    ): NotificationCompat.Action {
        val resultIntent = buildIntentFor<SaveMessageReceiver>(communication)
            .putExtra(SaveMessageReceiver.POST_ID, postId)
            .setIdentifier("${communication.kind.name}:${communication.parentId}:${communication.notificationId}:$postId")
        val pendingIntent: PendingIntent =
            PendingIntent.getBroadcast(
                context,
                communication.parentId.asRequestCode(),
                resultIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        return NotificationCompat.Action.Builder(
            R.drawable.baseline_bookmark_border_24,
            context.getString(R.string.push_notification_action_save),
            pendingIntent
        )
            .setShowsUserInterface(false)
            .build()
    }

    /**
     * The identifier makes the intent, and therefore its PendingIntent, unique for this notification: extras are not
     * part of the identity of a PendingIntent, and different communications can share the same id or request code.
     */
    private inline fun <reified T: BaseCommunicationNotificationReceiver>buildIntentFor(
        communication: PushCommunicationEntity
    ) = Intent(context, T::class.java)
        .putExtra(BaseCommunicationNotificationReceiver.KIND, communication.kind.name)
        .putExtra(BaseCommunicationNotificationReceiver.PARENT_ID, communication.parentId)
        .putExtra(BaseCommunicationNotificationReceiver.NOTIFICATION_ID, communication.notificationId)
        .setIdentifier("${communication.kind.name}:${communication.parentId}:${communication.notificationId}")

    private fun Long.asRequestCode() = (this % Int.MAX_VALUE).toInt()
}

