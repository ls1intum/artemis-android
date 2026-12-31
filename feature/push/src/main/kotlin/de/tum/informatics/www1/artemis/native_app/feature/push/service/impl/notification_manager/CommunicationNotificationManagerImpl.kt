package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.FileProvider
import androidx.core.content.LocusIdCompat
import androidx.room.withTransaction
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ArtemisNotificationManager
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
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
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.isConversation
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.sortKey
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.priorityClass
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationTap
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.DeleteNotificationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mark_as_read.MarkAsReadReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute.MuteConversationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.reply.ReplyReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ActiveNotificationsProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationText
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ConversationIcon
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ConversationParticipants
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ConversationShortcuts
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.GeneralNotificationTapToken
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImageFiles
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationPdfPreviews
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.PICTURE_WAIT
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ShortcutPublisher
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.awaitShown
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.isShown
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.joinAtMost
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationChannel
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.priorityClassOfChannel
import de.tum.informatics.www1.artemis.native_app.feature.push.session.NotificationSession
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Instant

private const val TAG = "CommunicationNotificationManagerImpl"

/**
 * Only the latest messages of a communication are shown, MessagingStyle does not display more of them.
 */
private const val MAX_SHOWN_MESSAGES = 25

/**
 * Handles communication notifications and pops them as communication style push notifications.
 * Uses a database to store previously sent notification.
 *
 * The notifications belong to the session they were received for: storing a message and posting its notification are
 * gated commits of that session (see [SessionGate.commitIfCurrent]), the notification is built in between, outside of
 * the gate. A session that ends in between removes what was stored, and the notification is not posted.
 */
internal class CommunicationNotificationManagerImpl(
    private val context: Context,
    private val dbProvider: PushCommunicationDatabaseProvider,
    private val artemisImageProvider: ArtemisImageProvider,
    private val accountDataService: AccountDataService,
    private val sessionGate: SessionGate,
    shortcutPublisher: ShortcutPublisher,
    private val notificationImages: NotificationImages,
    private val imageFiles: NotificationImageFiles,
    private val pdfPreviews: NotificationPdfPreviews,
    /**
     * The notifications that are really shown, the stored communications can outlive them.
     */
    private val activeNotifications: ActiveNotificationsProvider = ActiveNotificationsProvider.system(context),
    /**
     * Runs work that must not be bound to its caller, see [onNotificationTapped] and [loadImage].
     */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val imageWait: Duration = PICTURE_WAIT,
) : CommunicationNotificationManager, BaseNotificationManager {

    private val markwon by lazy { CommunicationNotificationText.createPlainTextMarkwon(context) }

    private val conversationShortcuts = ConversationShortcuts(context, shortcutPublisher)

    /**
     * Serializes all changes to the stored communications and their notifications, so that a notification is never
     * posted for a communication that is being deleted at the same time. It is only taken inside gated commits or
     * without the gate, never the other way round.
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
     * send two pushes for one post, e.g. an announcement that mentions the user. Kept in memory because the stored
     * messages have no post id and the schema stays unchanged, so after a restart of the process between the two
     * pushes the second one adds the message again.
     */
    private val storedMessageIds = mutableMapOf<PushCommunicationKey, MutableSet<Long>>()

    /**
     * Per notification, guarded by [mutex]: the number of the latest build that was started and of the latest build that
     * was posted. Two builds of the same messages can run at the same time, e.g. a push and a silent update, the older
     * one must not replace the notification of the newer one.
     */
    private val startedBuilds = mutableMapOf<Int, Long>()

    private val postedBuilds = mutableMapOf<Int, Long>()

    /**
     * Per notification, guarded by [mutex]: the loaded image, which is shown as long as the same message provides it, and
     * the image that is being loaded.
     */
    private val images = mutableMapOf<Int, MessageImage>()

    private val imageLoads = mutableMapOf<Int, ImageSource>()

    /**
     * Guarded by [mutex]: the notifications whose alert is still to be given. The first build of them that is posted
     * alerts, whichever it is; one that is discarded or cancelled leaves the alert to the others.
     */
    private val pendingAlerts = mutableSetOf<Int>()

    /**
     * The session the state above belongs to, guarded by [mutex]. The end of a session removes the stored communications
     * and the images without this class.
     */
    private var memorySession: SessionToken? = null

    val mutableFlags: Int
        get() = if (Build.VERSION.SDK_INT >= 31) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else PendingIntent.FLAG_UPDATE_CURRENT

    override suspend fun popNotification(
        token: SessionToken,
        artemisNotification: ArtemisNotification<CommunicationNotificationType>
    ) {
        val courseNotificationDTO = artemisNotification.courseNotificationDTO
        // Read before the commit, which must not wait for a flow.
        val clientId = accountDataService.getCachedAccountData()?.id
        val pop = sessionGate.commitIfCurrent(token) {
            mutex.withLock {
                forgetEndedSessionLocked(token)

                if (courseNotificationDTO.notificationType in conversationEndingTypes) {
                    removeConversationLocked(token, courseNotificationDTO)
                }

                val pushKey = PushCommunicationKey.from(courseNotificationDTO)
                val messageId = pushKey?.let { messageIdOf(it, courseNotificationDTO) }
                if (pushKey != null && messageId != null && messageId in storedMessageIds[pushKey].orEmpty()) {
                    return@withLock raisePriorityClassLocked(pushKey, courseNotificationDTO)
                }

                val stored = dbProvider.database.withTransaction {
                    val key = dbProvider.pushCommunicationDao.insertNotification(
                        artemisNotification = artemisNotification,
                        generateNotificationId = {
                            ArtemisNotificationManager.getNextNotificationId(context)
                        },
                        isPostFromAppUser = { content ->
                            content.authorId == clientId.toString()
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
        }

        // The notification was skipped, e.g. because it could not be parsed or was created by the app user, or the
        // session ended. Skipping it also keeps an earlier notification from being popped again by the app user's own post.
        // A second push for a stored message is skipped unless it raises the class.
        if (pop == null) return

        if (pop.messages.isEmpty()) return
        popCommunicationNotification(token, pop)
    }

    private fun forgetEndedSessionLocked(token: SessionToken) {
        if (memorySession == token) return
        latestPriorityClasses.clear()
        storedMessageIds.clear()
        images.clear()
        imageLoads.clear()
        pendingAlerts.clear()
        memorySession = token
    }

    /**
     * The user was removed from the conversation or it was deleted: its notifications are cleared and its shortcut is
     * removed, also from the conversation settings of the system. The target of the push has no conversation, see
     * NotificationTargetGenerator, so the conversation is the channel of the push.
     */
    private suspend fun removeConversationLocked(token: SessionToken, courseNotificationDTO: CourseNotificationDTO) {
        val courseId = courseNotificationDTO.courseId
        val conversationId = courseNotificationDTO.parameters.channelId ?: return
        // The targets of other removals have the conversation 0, they must not be cleared.
        if (courseId <= 0L || conversationId <= 0L) return

        deleteConversationCommunicationsLocked(courseId, conversationId)
        conversationShortcuts.remove(token, courseId, conversationId)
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
     * The id that tells the messages of a communication apart: the post in a conversation, the reply in a thread.
     */
    private fun messageIdOf(key: PushCommunicationKey, courseNotificationDTO: CourseNotificationDTO): Long? {
        val parameters = courseNotificationDTO.parameters
        return when (key.kind) {
            PushCommunicationKind.CONVERSATION -> parameters.postId
            PushCommunicationKind.THREAD -> parameters.replyId?.takeIf { it > 0L }
            PushCommunicationKind.CHANNEL_MANAGEMENT -> null
        }
    }

    /**
     * A notification to post after [mutex] is released. Its messages are read while holding the mutex, which is also
     * held while the pop is created.
     */
    private inner class PendingPop(
        val communication: PushCommunicationEntity,
        val messages: List<CommunicationMessageEntity>,
        silent: Boolean
    ) {
        /**
         * The number of the build, counted when its messages are read, so that the builds of a notification are
         * ordered like their messages, whichever of them takes longer to prepare.
         */
        val build: Long = ((startedBuilds[communication.notificationId] ?: 0L) + 1).also { next ->
            startedBuilds[communication.notificationId] = next
        }

        /**
         * A newer build replaces an older one that is still being prepared, which is then discarded. If an alert is
         * still to be given, the newer one may give it in place of the older one.
         */
        val silent: Boolean = silent && communication.notificationId !in pendingAlerts

        init {
            if (!this.silent) pendingAlerts += communication.notificationId
        }
    }

    override suspend fun hasCommunication(key: PushCommunicationKey, notificationId: Int): Boolean {
        val communication = dbProvider.pushCommunicationDao.findCommunication(key.kind, key.id)
        return communication?.notificationId == notificationId
    }

    override suspend fun addSelfMessage(
        token: SessionToken,
        key: PushCommunicationKey,
        notificationId: Int,
        authorId: String,
        authorName: String,
        authorImageUrl: String?,
        body: String,
        date: Instant
    ) {
        val pop = sessionGate.commitIfCurrent(token) {
            mutex.withLock {
                val isAdded = dbProvider.pushCommunicationDao.insertSelfMessage(
                    key = key,
                    notificationId = notificationId,
                    authorId = authorId,
                    authorName = authorName,
                    authorImageUrl = authorImageUrl,
                    body = body,
                    date = date
                )
                if (isAdded) readCommunication(key)?.let { PendingPop(it.first, it.second, silent = true) } else null
            }
        }

        if (pop != null) {
            popCommunicationNotification(token, pop)
        }
    }

    override suspend fun repopNotification(token: SessionToken, key: PushCommunicationKey) {
        val pop = mutex.withLock {
            readCommunication(key)?.let { PendingPop(it.first, it.second, silent = true) }
        } ?: return
        popCommunicationNotification(token, pop)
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
     * Posts the notification right away, with its image only if that is loaded already. Otherwise the image is loaded
     * afterwards and added silently, see [loadImage].
     */
    private suspend fun popCommunicationNotification(token: SessionToken, pop: PendingPop) {
        val source = postCommunicationNotification(token, pop) ?: return
        scope.launch { loadImage(token, pop.communication, source) }.joinAtMost(imageWait)
    }

    /**
     * The participants are prepared without holding the mutex, because loading the profile images can take long and
     * actions of other notifications must not wait for it. The final build, from the communication as it is stored
     * now, and the resolution of the channel and the image happen while holding the mutex, so that the post reflects the
     * latest push, the latest stored type and the latest image. The notification is only posted if the communication
     * still has exactly these messages: a deleted communication must not reappear, a newer message posts its own
     * notification. Nothing is posted once the session of [token] has ended.
     * @param isImageUpdate true if the build only adds an image, it then does not bring back a dismissed notification.
     * @return the image to load for the posted notification, null if there is none or it is loaded or being loaded.
     */
    private suspend fun postCommunicationNotification(
        token: SessionToken,
        pop: PendingPop,
        isImageUpdate: Boolean = false
    ): ImageSource? {
        val communication = pop.communication
        val messages = pop.messages
        val silent = pop.silent
        val build = pop.build
        // The user of the style is the user of the app, messages they sent themselves are shown as theirs.
        val account = accountDataService.getCachedAccountData()
        // Only the latest messages are shown, the others do not need to be prepared.
        val shownMessages = messages.takeLast(MAX_SHOWN_MESSAGES)
        // The push of a reply carries no conversation type, a thread takes it from its stored conversation, so that a
        // reply in a direct message shows the avatar of the other person like the direct message.
        val conversation = if (communication.kind == PushCommunicationKind.THREAD) {
            dbProvider.pushCommunicationDao.findCommunication(PushCommunicationKind.CONVERSATION, communication.target.conversationId)
        } else {
            null
        }
        val participants = ConversationParticipants.load(
            context = context,
            artemisImageProvider = artemisImageProvider,
            messages = shownMessages,
            userId = account?.id?.toString(),
            conversationType = communication.conversationType ?: conversation?.conversationType
        )
        val notificationId = communication.notificationId
        val source = findImageSource(messages)
        return sessionGate.commitIfCurrent(token) {
            mutex.withLock {
                val current = readCommunication(communication.key)
                val isUnchanged = current != null &&
                        current.first.notificationId == communication.notificationId &&
                        current.second.lastOrNull()?.id == messages.lastOrNull()?.id
                val isNewestBuild = build > (postedBuilds[notificationId] ?: 0L)
                if (current == null || !isUnchanged || !isNewestBuild) return@withLock null
                // A build that gives the alert of a newer message in its place is no mere update.
                if (isImageUpdate && silent && !activeNotifications.isShown(notificationId)) return@withLock null

                val latest = current.first
                val image = images[notificationId]?.takeIf { it.source == source && it.file.isFile }
                val hasCaption = image != null && hasCaption(shownMessages.first { it.id == image.source.messageId }, image.source)
                // The system keeps only the latest messages, an image with a caption takes two of them. The oldest message
                // makes room, so that the system does not drop an image without its caption.
                val styledMessages = if (hasCaption && shownMessages.size >= MAX_SHOWN_MESSAGES) shownMessages.drop(1) else shownMessages
                val style = buildMessagingStyle(communication, conversation, styledMessages, participants, account, image)
                val priorityClass = priorityClassLocked(latest)
                // Published right before the post, so that a removal of the conversation cannot come in between.
                val shortcutId = if (priorityClass.isConversation) {
                    publishShortcutLocked(token, latest, participants)
                } else {
                    null
                }
                // The alert of these messages is given once, by whichever of their builds is posted first.
                val alerts = !silent && pendingAlerts.remove(notificationId)
                val notification = buildCommunicationNotification(
                    token = token,
                    communication = latest,
                    conversation = conversation,
                    style = style,
                    participants = participants,
                    silent = !alerts,
                    priorityClass = priorityClass,
                    shortcutId = shortcutId,
                    // All stored messages of other persons, also those that are no longer shown, so that the number at
                    // the app icon tells how many messages are new. Replies of the user from the notification do not
                    // count. Without the account they cannot be told apart, the number is then left to the launcher.
                    incomingMessageCount = account?.id?.toString()?.let { userId ->
                        current.second.count { message -> message.authorId != userId }
                    }
                )
                // Posted in the group lock, so that a removal from the group cannot cancel the summary in between.
                CommunicationNotificationSummary.withGroupLock {
                    popNotification(context, notification, communication.notificationId)
                    CommunicationNotificationSummary.reconcile(
                        context = context,
                        token = token,
                        courseId = communication.target.courseId,
                        activeNotifications = activeNotifications,
                        courseTitle = communication.courseTitle,
                        posted = communication.notificationId to notification
                    )
                }
                postedBuilds[notificationId] = build
                if (image == null) images.remove(notificationId)?.file?.delete()
                imageFiles.prune(
                    now = System.currentTimeMillis(),
                    inUse = images.values.map { it.file },
                    shown = activeNotifications.activeNotifications().map { it.notification } + notification
                )

                // Several messages can arrive while an image is loaded, it is loaded only once for all of them.
                val isLoadNeeded = source != null && image == null && imageLoads[notificationId] != source
                if (isLoadNeeded) imageLoads[notificationId] = source
                source?.takeIf { isLoadNeeded }
            }
        }
    }

    /**
     * Loads the image of a posted notification and posts it again with the image, without an alert. A build that is
     * posted after the image was loaded shows it as well, whether or not it was started before. If the notification was
     * dismissed or its messages got a newer image in the meantime, the image is discarded.
     */
    private suspend fun loadImage(token: SessionToken, communication: PushCommunicationEntity, source: ImageSource) {
        val notificationId = communication.notificationId
        var image: MessageImage? = null
        var isKept = false
        try {
            image = prepareMessageImage(token, communication, source)
            // The dismissal of a notification is reported a moment later, only the system knows about it right away.
            val isShown = image != null && activeNotifications.awaitShown(notificationId)
            val pop = sessionGate.commitIfCurrent(token) {
                mutex.withLock {
                    if (imageLoads[notificationId] != source) return@withLock null
                    imageLoads.remove(notificationId)
                    val loaded = image?.takeIf { isShown } ?: return@withLock null
                    val (current, messages) = readCommunication(communication.key) ?: return@withLock null
                    if (current.notificationId != notificationId || findImageSource(messages) != source) return@withLock null

                    images.put(notificationId, loaded)?.file?.delete()
                    isKept = true
                    PendingPop(current, messages, silent = true)
                }
            }
            if (pop != null) postCommunicationNotification(token, pop, isImageUpdate = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not show the image of a notification", e)
        } finally {
            if (!isKept) {
                image?.file?.delete()
                // The notification is shown without the image, a later build loads it again.
                withContext(NonCancellable) {
                    mutex.withLock { imageLoads.remove(notificationId, source) }
                }
            }
        }
    }

    /**
     * The image or pdf in the text of a message that the notification shows.
     */
    private data class ImageSource(val messageId: Long, val path: String, val isPdf: Boolean) {
        /**
         * The path of the image that the text of the message leaves out. The name of a pdf stays in the text.
         */
        val shownImagePath: String?
            get() = path.takeUnless { isPdf }
    }

    /**
     * The image of a message, or the preview of the first page of its pdf, written to a file that the system reads
     * through the file provider of the app.
     */
    private class MessageImage(val source: ImageSource, val file: File, val uri: Uri)

    /**
     * The first image of the newest shown message that has an image or a pdf, else its first pdf.
     * @return null if no message has one, or if it is in the oldest message and that has to make room for its caption.
     */
    private fun findImageSource(messages: List<CommunicationMessageEntity>): ImageSource? {
        val shownMessages = messages.takeLast(MAX_SHOWN_MESSAGES)
        return shownMessages.asReversed().firstNotNullOfOrNull { message ->
            val source = CommunicationNotificationText.firstImagePath(message.text, markwon)
                ?.let { path -> ImageSource(message.id, path, isPdf = false) }
                ?: CommunicationNotificationText.firstPdfPath(message.text, markwon)
                    ?.let { path -> ImageSource(message.id, path, isPdf = true) }
            source?.let { message to it }
        }?.let { (message, source) ->
            val hasNoRoom = shownMessages.size >= MAX_SHOWN_MESSAGES && message == shownMessages.first() && hasCaption(message, source)
            source.takeUnless { hasNoRoom }
        }
    }

    private fun hasCaption(message: CommunicationMessageEntity, source: ImageSource): Boolean =
        CommunicationNotificationText.toPlainText(message.text, markwon, source.shownImagePath).isNotBlank()

    /**
     * Loads the image or the preview of the pdf. Only files of the server are loaded, a pdf is rendered in an isolated
     * process. The files are written in gated commits, so that none of them appears after the end of the session removed
     * its files.
     * @return null if it could not be loaded, the message then shows its text only.
     */
    private suspend fun prepareMessageImage(
        token: SessionToken,
        communication: PushCommunicationEntity,
        source: ImageSource
    ): MessageImage? {
        val file = if (source.isPdf) {
            preparePdfPreview(token, communication, source.path)
        } else {
            notificationImages.load(token, source.path)?.let { bitmap ->
                createImageFile(token) { imageFiles.write(communication.notificationId, bitmap) }
            }
        } ?: return null
        return try {
            MessageImage(source, file, FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))
        } catch (_: IllegalArgumentException) {
            file.delete()
            null
        }
    }

    /**
     * Creates a file in a gated commit. A cancellation can discard the result of a commit that was done, the file is
     * deleted then.
     * @return the file, null if the session has ended or it could not be created.
     */
    private suspend fun createImageFile(token: SessionToken, create: suspend () -> File?): File? {
        var file: File? = null
        try {
            sessionGate.commitIfCurrent(token) { file = create() }
        } catch (e: CancellationException) {
            file?.delete()
            throw e
        }
        return file
    }

    /**
     * Renders the first page of the pdf into a partial file, which is only published if the notification and the
     * session are still the ones it was rendered for.
     * @return the published preview, null if it could not be rendered or is not needed anymore.
     */
    private suspend fun preparePdfPreview(token: SessionToken, communication: PushCommunicationEntity, path: String): File? {
        val partial = sessionGate.commitIfCurrent(token) { imageFiles.newPartial(communication.notificationId) } ?: return null
        try {
            if (!pdfPreviews.render(token, path, partial)) return null
            return createImageFile(token) {
                mutex.withLock {
                    val current = dbProvider.pushCommunicationDao.findCommunication(communication.key.kind, communication.key.id)
                    if (current?.notificationId == communication.notificationId) imageFiles.publish(partial) else null
                }
            }
        } finally {
            // Gone once published, otherwise the render is discarded.
            partial.delete()
        }
    }

    /**
     * Must be called in a gated commit of the session of [token], so that a shortcut is never published after the end
     * of the session removed its shortcuts.
     * @return the id of the shortcut, null if the communication has no conversation or the system rejected the
     * shortcut.
     */
    private suspend fun publishShortcutLocked(
        token: SessionToken,
        communication: PushCommunicationEntity,
        participants: ConversationParticipants
    ): String? {
        val target = communication.target
        if (target.courseId <= 0L || target.conversationId <= 0L) return null
        val conversation = if (communication.kind == PushCommunicationKind.THREAD) {
            dbProvider.pushCommunicationDao.findCommunication(PushCommunicationKind.CONVERSATION, target.conversationId)
        } else {
            null
        }
        // The notification is still posted, only not as a conversation, if the system rejects the shortcut, e.g.
        // because of a full shortcut quota or a locked user.
        return try {
            conversationShortcuts.publish(token, communication, participants, conversation)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Could not publish the conversation shortcut", e)
            null
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Could not publish the conversation shortcut", e)
            null
        }
    }

    private fun buildPublicVersion(
        communication: PushCommunicationEntity,
        conversation: PushCommunicationEntity?,
        style: NotificationCompat.MessagingStyle,
        priorityClass: NotificationPriorityClass
    ): Notification {
        // The newest message of another person, a message of the user has no sender. Without the account, the user has
        // no key and every message has a sender, the newest one may be the user's own, so no sender is named.
        val sender = style.messages.lastOrNull { message -> message.person != null }?.person?.name
            ?.takeIf { style.user.key != null }
        val title = CommunicationNotificationText.publicTitle(
            context = context,
            communication = communication,
            conversation = conversation,
            sender = if (priorityClass.isConversation) sender else null
        )
        return NotificationCompat.Builder(context, priorityClass.notificationChannel.id)
            .setSmallIcon(R.drawable.push_notification_icon)
            .setContentTitle(title)
            .build()
    }

    /**
     * @param conversation the stored communication of the conversation of a thread, null if there is none.
     * @param shortcutId the shortcut of the conversation, without it the system does not show the notification as a
     * conversation.
     */
    private fun buildCommunicationNotification(
        token: SessionToken,
        communication: PushCommunicationEntity,
        conversation: PushCommunicationEntity?,
        style: NotificationCompat.MessagingStyle,
        participants: ConversationParticipants,
        silent: Boolean,
        priorityClass: NotificationPriorityClass,
        shortcutId: String?,
        incomingMessageCount: Int?
    ): Notification {
        return NotificationCompat.Builder(context, priorityClass.notificationChannel.id)
            .apply {
                // The shortcut gives a conversation its icon. Without one, e.g. for a hint or a shortcut the system
                // rejected, the large icon shows the kind of the conversation. A thread whose conversation is no longer
                // stored keeps the shortcut published before, its icon must not be replaced by one built from the reply.
                if (shortcutId == null) {
                    setLargeIcon(ConversationIcon.of(context, conversation ?: communication, participants).toIcon(context))
                }
            }
            .apply {
                if (priorityClass.isConversation) {
                    setStyle(style)
                } else {
                    // A hint about a conversation, e.g. being added to a channel, is a normal notification with the
                    // conversation as its title and image.
                    val text = style.messages.lastOrNull()?.text?.toString().orEmpty()
                    setContentTitle(style.conversationTitle)
                    setContentText(text)
                    setStyle(NotificationCompat.BigTextStyle().bigText(text))
                }
            }
            .setSmallIcon(R.drawable.push_notification_icon)
            .setAutoCancel(true)
            .setSilent(silent)
            .setSortKey(priorityClass.sortKey)
            .apply {
                // Launchers that show a number at the app icon add up the numbers of all notifications.
                if (incomingMessageCount != null) setNumber(incomingMessageCount.coerceAtLeast(1))
            }
            // A lock screen that hides sensitive content shows who wrote in which conversation, not the message.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(buildPublicVersion(communication, conversation, style, priorityClass))
            .apply {
                if (priorityClass.isConversation) setCategory(NotificationCompat.CATEGORY_MESSAGE)
                if (shortcutId != null) {
                    setShortcutId(shortcutId)
                    setLocusId(LocusIdCompat(shortcutId))
                }
            }
            .setContentIntent(
                NotificationTargetManager.getMetisContentIntent(
                    context = context,
                    notificationTarget = communication.target
                ) {
                    CommunicationNotificationTap.putCommunication(
                        this,
                        token,
                        communication.key,
                        communication.notificationId
                    )
                }
            )
            .apply {
                // Every notification of a course, also a conversation, is in the group of its course, which names the
                // course in its header. The sort key orders the group by priority.
                val courseId = communication.target.courseId
                if (courseId > 0L) setGroup(CommunicationNotificationSummary.groupKey(courseId))
            }
            .setDeleteIntent(
                constructDeletionIntent(
                    context = context,
                    token = token,
                    communication = communication
                )
            )
            .apply {
                // There is nothing to reply to, mark as read or mute when being added to or removed from a conversation.
                if (!ChannelManagementNotificationKey.isChannelManagement(communication.notificationType)) {
                    // Announcements cannot be answered with a new top-level message, see PushCommunicationEntity.supportsReply.
                    if (communication.supportsReply) {
                        addAction(
                            buildDirectReplyAction(
                                context = context,
                                token = token,
                                communication = communication,
                                notificationId = communication.notificationId
                            )
                        )
                    }
                    addAction(
                        buildMarkAsReadAction(
                            context = context,
                            token = token,
                            communication = communication,
                        )
                    )
                    addAction(
                        buildMuteAction(
                            context = context,
                            token = token,
                            communication = communication,
                        )
                    )
                }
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

    override suspend fun deleteCourseCommunications(courseId: Long, removedAt: Long) = mutex.withLock {
        // Only what the system removed with the summary is deleted. A notification that is shown again, e.g. because
        // a message arrived between the tap and this cleanup, belongs to a newer message and is kept, also while the
        // system does not list it yet.
        val shownIds = shownNotificationIds() + CommunicationNotificationSummary.postedAfter(courseId, since = removedAt)
        val communications = dbProvider.pushCommunicationDao.getCommunications().filter { communication ->
            communication.target.courseId == courseId && communication.notificationId !in shownIds
        }
        deleteCommunicationsLocked(communications)
        // Also when nothing is stored for the course anymore, the dismissed summary must not stay.
        CommunicationNotificationSummary.reconcile(context, currentToken(), courseId, activeNotifications, groupRemovedAt = removedAt)
    }

    override fun onNotificationTapped(token: SessionToken, tap: CommunicationNotificationTap.Tap) {
        val tappedAt = SystemClock.elapsedRealtime()
        scope.launch {
            sessionGate.commitIfCurrent(token) {
                when (tap) {
                    is CommunicationNotificationTap.Tap.Communication -> deleteCommunication(tap.key, tap.notificationId)
                    is CommunicationNotificationTap.Tap.Course -> deleteCourseCommunications(tap.courseId, removedAt = tappedAt)
                    is CommunicationNotificationTap.Tap.General -> {
                        // Another app can start the activity with any extras, only a tap the app named itself counts.
                        if (GeneralNotificationTapToken.isValid(context, tap.courseId, tap.notificationId, tap.tapToken)) {
                            CommunicationNotificationSummary.removeChild(
                                context = context,
                                token = token,
                                courseId = tap.courseId,
                                notificationId = tap.notificationId,
                                activeNotifications = activeNotifications
                            )
                        }
                    }
                }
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
            images.remove(communication.notificationId)?.file?.delete()
            imageLoads.remove(communication.notificationId)
            pendingAlerts.remove(communication.notificationId)
        }

        val notificationManager = NotificationManagerCompat.from(context)
        communications.forEach { communication ->
            notificationManager.cancel(communication.notificationId)
        }

        val token = currentToken()
        val cancelledIds = communications.map { it.notificationId }.toSet()
        communications
            .map { it.target.courseId }
            .filter { courseId -> courseId > 0L }
            .toSet()
            .forEach { courseId ->
                CommunicationNotificationSummary.reconcile(context, token, courseId, activeNotifications, cancelledIds = cancelledIds)
            }
    }

    /**
     * The methods that delete run in a commit of the current session, which cannot end meanwhile.
     */
    private fun currentToken(): SessionToken? = sessionGate.currentSnapshot()?.token

    /**
     * The ids of the notifications of communications that are shown, the summaries use a tag.
     */
    private fun shownNotificationIds(): Set<Int> = activeNotifications.activeNotifications()
        .filter { it.tag == null }
        .map { it.id }
        .toSet()

    /**
     * @param conversation the stored communication of the conversation of a thread, null if there is none.
     * @param messages the messages to show.
     * @param account the account of the app user, null if not known.
     */
    private fun buildMessagingStyle(
        communication: PushCommunicationEntity,
        conversation: PushCommunicationEntity?,
        messages: List<CommunicationMessageEntity>,
        participants: ConversationParticipants,
        account: Account?,
        image: MessageImage? = null
    ): NotificationCompat.MessagingStyle {
        val userId = account?.id?.toString()
        val userName = account?.humanReadableName?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.push_notification_messaging_user_fallback_name)
        val user = Person.Builder()
            .setKey(userId)
            .setName(userName)
            .build()

        val style = NotificationCompat.MessagingStyle(user)
        messages.forEach { message ->
            val hasImage = image?.source?.messageId == message.id
            // The shown image needs no description in the text.
            val text = getChannelManagementText(communication)
                ?: CommunicationNotificationText.toPlainText(message.text, markwon, image?.source?.shownImagePath?.takeIf { hasImage })
            val imageText = context.getString(R.string.push_notification_message_image)
            val dataText = if (hasImage && image.source.isPdf) context.getString(R.string.push_notification_message_pdf) else imageText
            // A message without a sender is a message of the user.
            val sender = participants.senderOf(message)
            val time = message.date.toEpochMilliseconds()
            if (hasImage) {
                // The system shows only the image of a message with one, its text is only shown where the image
                // cannot be. The text therefore follows as its own message, below the image like a caption.
                style.addMessage(
                    NotificationCompat.MessagingStyle.Message(dataText, time, sender).setData("image/jpeg", image.uri)
                )
                if (text.isNotBlank()) style.addMessage(NotificationCompat.MessagingStyle.Message(text, time, sender))
            } else {
                // A message of only an image whose image could not be loaded still needs a text.
                val isImageMessage = CommunicationNotificationText.firstImagePath(message.text, markwon) != null
                style.addMessage(
                    NotificationCompat.MessagingStyle.Message(text.ifBlank { if (isImageMessage) imageText else text }, time, sender)
                )
            }
        }

        // Only a one-to-one chat has a single other person. An announcement, a channel and a group chat show the sender
        // and the avatar of each message. A thread takes the type of its stored conversation.
        val conversationType = (conversation ?: communication).conversationType
        style.isGroupConversation = conversationType != CommunicationNotificationConversationType.ONE_TO_ONE_CHAT

        style.conversationTitle = CommunicationNotificationText.conversationTitle(context, communication, participants, conversation)

        return style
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

    private fun constructDeletionIntent(
        context: Context,
        token: SessionToken,
        communication: PushCommunicationEntity
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        NotificationSession.requestCode(communication.notificationId, token),
        buildIntentFor<DeleteNotificationReceiver>(token, communication),
        PendingIntent.FLAG_IMMUTABLE
    )

    private fun buildDirectReplyAction(
        context: Context,
        token: SessionToken,
        communication: PushCommunicationEntity,
        notificationId: Int
    ): NotificationCompat.Action {
        val replyText = context.getString(R.string.push_notification_action_reply)
        val remoteInput = RemoteInput
            .Builder(ReplyReceiver.REPLY_INTENT_KEY)
            .setLabel(replyText)
            .build()

        val resultIntent = buildIntentFor<ReplyReceiver>(token, communication)
        val pendingIntent: PendingIntent =
            PendingIntent.getBroadcast(
                context,
                NotificationSession.requestCode(notificationId, token),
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
        token: SessionToken,
        communication: PushCommunicationEntity,
    ): NotificationCompat.Action {
        val resultIntent = buildIntentFor<MarkAsReadReceiver>(token, communication)
        val pendingIntent: PendingIntent =
            PendingIntent.getBroadcast(
                context,
                NotificationSession.requestCode(communication.notificationId, token),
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
        token: SessionToken,
        communication: PushCommunicationEntity,
    ): NotificationCompat.Action {
        val resultIntent = buildIntentFor<MuteConversationReceiver>(token, communication)
        val pendingIntent: PendingIntent =
            PendingIntent.getBroadcast(
                context,
                NotificationSession.requestCode(communication.notificationId, token),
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
     * The identifier makes the intent, and therefore its PendingIntent, unique for this notification of this session:
     * extras are not part of the identity of a PendingIntent, and different communications can share the same id or
     * request code.
     */
    private inline fun <reified T: BaseCommunicationNotificationReceiver>buildIntentFor(
        token: SessionToken,
        communication: PushCommunicationEntity
    ) = NotificationSession.put(Intent(context, T::class.java), token)
        .putExtra(BaseCommunicationNotificationReceiver.KIND, communication.kind.name)
        .putExtra(BaseCommunicationNotificationReceiver.PARENT_ID, communication.parentId)
        .putExtra(BaseCommunicationNotificationReceiver.NOTIFICATION_ID, communication.notificationId)
        .setIdentifier(
            "${communication.kind.name}:${communication.parentId}:${communication.notificationId}:" +
                    NotificationSession.identity(token)
        )

    private companion object {
        /**
         * The pushes after which the conversation is not accessible for the user anymore.
         */
        val conversationEndingTypes = setOf(
            StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION,
            StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION
        )
    }
}

