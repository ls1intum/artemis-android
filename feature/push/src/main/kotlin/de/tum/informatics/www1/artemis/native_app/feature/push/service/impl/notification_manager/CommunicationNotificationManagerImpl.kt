package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
import de.tum.informatics.www1.artemis.native_app.core.common.ArtemisNotificationChannel
import de.tum.informatics.www1.artemis.native_app.core.common.markdown.ArtemisMarkdownTransformer
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ArtemisNotificationManager
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationMessageEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationNotificationConversationType
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ChannelManagementNotificationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.DeleteNotificationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mark_as_read.MarkAsReadReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute.MuteConversationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.reply.ReplyReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.toCircleShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.time.Instant

private const val TAG = "CommunicationNotificationManagerImpl"
private const val MIGRATION_PREFERENCES = "push_communication_migrations"
private const val KEY_CHANNEL_MANAGEMENT_GROUPS_PER_EVENT = "channel_management_groups_per_event_v1"
private const val KEY_REPLY_GROUPS_BY_ROOT_POST = "reply_groups_by_root_post_v1"

/**
 * Handles communication notifications and pops them as communication style push notifications.
 * Uses a database to store previously sent notification.
 */
internal class CommunicationNotificationManagerImpl(
    private val context: Context,
    private val dbProvider: PushCommunicationDatabaseProvider,
    private val artemisImageProvider: ArtemisImageProvider,
    private val accountDataService: AccountDataService,
) : CommunicationNotificationManager, BaseNotificationManager {

    val mutableFlags: Int
        get() = if (Build.VERSION.SDK_INT >= 31) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else PendingIntent.FLAG_UPDATE_CURRENT

    override suspend fun popNotification(
        artemisNotification: ArtemisNotification<CommunicationNotificationType>
    ) {
        cleanUpLegacyChannelManagementGroupsOnce()
        cleanUpLegacyReplyGroupsOnce()

        var isPostFromAppUser = false
        val stored = dbProvider.database.withTransaction {
            val parentId = dbProvider.pushCommunicationDao.insertNotification(
                artemisNotification = artemisNotification,
                generateNotificationId = {
                    ArtemisNotificationManager.getNextNotificationId(context)
                },
                isPostFromAppUser = { content ->
                    isPostFromAppUser = content.authorId == getClientId().toString()
                    isPostFromAppUser
                }
            ) ?: return@withTransaction null

            val communication = dbProvider.pushCommunicationDao.getCommunication(parentId)

            val messages = dbProvider.pushCommunicationDao.getCommunicationMessages(
                parentId
            )

            communication to messages
        }

        // The notification was skipped, e.g. because it could not be parsed or was created by the app user.
        if (stored == null) return
        val (communication, messages) = stored

        // Without this check, we would pop previous notifications in the following scenario:
        // 1. App user creates post1.
        // 2. Other user replies answer1 in post1's thread.
        //      -> User gets notification for answer1 (desired).
        // 3. App user replies answer2 in post1's thread.
        //      -> User would get not get notification for answer2 (desired).
        //      -> BUT: Notification for answer1 would be popped again (not desired).
        if (isPostFromAppUser) return

        if (messages.isEmpty()) return
        popCommunicationNotification(communication, messages)
    }

    /**
     * Older app versions stored all "added to" notifications under the shared key -1 and all "removed from" and
     * "deleted" notifications under 0, so they replaced each other and kept the first title.
     * Those groups are removed once, before the first notification is stored with its own key.
     */
    // commit() instead of apply(): the flag must be stored before the new notification is inserted.
    @SuppressLint("ApplySharedPref")
    private suspend fun cleanUpLegacyChannelManagementGroupsOnce() {
        val preferences = context.getSharedPreferences(MIGRATION_PREFERENCES, Context.MODE_PRIVATE)
        if (preferences.getBoolean(KEY_CHANNEL_MANAGEMENT_GROUPS_PER_EVENT, false)) return

        val legacyNotificationIds = dbProvider.database.withTransaction {
            ChannelManagementNotificationKey.legacySharedKeys.mapNotNull { legacyKey ->
                val communication = dbProvider.pushCommunicationDao.findCommunication(legacyKey) ?: return@mapNotNull null
                dbProvider.pushCommunicationDao.deleteCommunication(legacyKey)
                communication.notificationId
            }
        }

        val notificationManager = NotificationManagerCompat.from(context)
        legacyNotificationIds.forEach { notificationId ->
            notificationManager.cancel(notificationId)
        }

        // Persisted synchronously, so that a new notification can never be removed by a later cleanup.
        preferences.edit().putBoolean(KEY_CHANNEL_MANAGEMENT_GROUPS_PER_EVENT, true).commit()
    }

    /**
     * Older app versions grouped reply notifications by the id of the reply instead of the id of the thread's root post.
     * Those groups cannot be extended correctly anymore and their tap target and reply action point to the reply.
     * They are removed once, before the first notification is stored with the corrected grouping.
     */
    // commit() instead of apply(): the flag must be stored before the new notification is inserted.
    @SuppressLint("ApplySharedPref")
    private suspend fun cleanUpLegacyReplyGroupsOnce() {
        val preferences = context.getSharedPreferences(MIGRATION_PREFERENCES, Context.MODE_PRIVATE)
        if (preferences.getBoolean(KEY_REPLY_GROUPS_BY_ROOT_POST, false)) return

        val legacyNotificationIds = dbProvider.database.withTransaction {
            val legacyCommunications = dbProvider.pushCommunicationDao.getCommunicationsOfTypes(
                ReplyPostCommunicationNotificationType.entries.map { it.name }
            )
            legacyCommunications.forEach { communication ->
                dbProvider.pushCommunicationDao.deleteCommunication(communication.parentId)
            }
            legacyCommunications.map { it.notificationId }
        }

        val notificationManager = NotificationManagerCompat.from(context)
        legacyNotificationIds.forEach { notificationId ->
            notificationManager.cancel(notificationId)
        }

        // Persisted synchronously, so that a new notification can never be removed by a later cleanup.
        preferences.edit().putBoolean(KEY_REPLY_GROUPS_BY_ROOT_POST, true).commit()
    }

    private suspend fun getClientId(): Long? {
        val accountData = accountDataService.getCachedAccountData()
        return accountData?.id
    }

    override suspend fun addSelfMessage(
        parentId: Long,
        authorLoginName: String,
        authorName: String,
        authorImageUrl: String?,
        body: String,
        date: Instant
    ) {
        dbProvider.pushCommunicationDao.insertSelfMessage(
            parentId = parentId,
            authorLoginName = authorLoginName,
            authorName = authorName,
            authorImageUrl = authorImageUrl,
            body = body,
            date = date
        )
        repopNotification(parentId)
    }

    override suspend fun repopNotification(
        parentId: Long
    ) {
        val (communication, messages) = dbProvider.database.withTransaction {
            if (!dbProvider.pushCommunicationDao.hasPushCommunication(parentId)
            ) return@withTransaction null to null

            val communication = dbProvider.pushCommunicationDao.getCommunication(parentId)

            val messages = dbProvider.pushCommunicationDao.getCommunicationMessages(parentId)

            communication to messages
        }

        if (communication != null && messages != null) {
            popCommunicationNotification(communication, messages, silent = true)
        }
    }

    private fun popCommunicationNotification(
        communication: PushCommunicationEntity,
        messages: List<CommunicationMessageEntity>,
        silent: Boolean = false
    ) {
        val notificationChannel: ArtemisNotificationChannel =
            ArtemisNotificationChannel.CommunicationNotificationChannel

        val notification = NotificationCompat.Builder(context, notificationChannel.id)
            .setStyle(buildMessagingStyle(communication, messages))
            .setSmallIcon(R.drawable.push_notification_icon)
            .setAutoCancel(true)
            .setSilent(silent)
            .setContentIntent(
                NotificationTargetManager.getMetisContentIntent(
                    context = context,
                    notificationTarget = communication.target
                )
            )
            .setDeleteIntent(
                constructDeletionIntent(
                    context = context,
                    parentId = communication.parentId
                )
            )
            .apply {
                // There is nothing to reply to, mark as read or mute when being added to or removed from a conversation.
                if (!ChannelManagementNotificationKey.isChannelManagement(communication.notificationType)) {
                    addAction(
                        buildDirectReplyAction(
                            context = context,
                            communication = communication,
                            notificationId = communication.notificationId
                        )
                    )
                    addAction(
                        buildMarkAsReadAction(
                            context = context,
                            communication = communication,
                        )
                    )
                    addAction(
                        buildMuteAction(
                            context = context,
                            communication = communication,
                        )
                    )
                }
            }
            .build()

        popNotification(context, notification, communication.notificationId)
    }


    override suspend fun deleteCommunication(parentId: Long) {
        val notificationId = dbProvider.database.withTransaction {
            if (!dbProvider.pushCommunicationDao.hasPushCommunication(parentId)
            ) return@withTransaction null

            val communication = dbProvider.pushCommunicationDao.getCommunication(parentId)
            dbProvider.pushCommunicationDao.deleteCommunication(parentId)
            communication.notificationId
        }

        if (notificationId != null) {
            NotificationManagerCompat
                .from(context)
                .cancel(notificationId)
        }
    }

    private fun buildMessagingStyle(
        communication: PushCommunicationEntity,
        messages: List<CommunicationMessageEntity>
    ): NotificationCompat.MessagingStyle = runBlocking {
        val firstMessage = messages.first()
        val person = Person.Builder().setName(firstMessage.authorName).build()

        val style = NotificationCompat.MessagingStyle(person)
        messages.forEach { message ->
            val icon = withContext(Dispatchers.IO) {
                getMessageIcon(message)
            }

            style.addMessage(
                NotificationCompat.MessagingStyle.Message(
                    getChannelManagementText(communication)
                        ?: ArtemisMarkdownTransformer.Default.transformMarkdown(message.text),
                    message.date.toEpochMilliseconds(),
                    Person.Builder()
                        .setIcon(icon)
                        .setName(message.authorName)
                        .build()
                )
            )
        }

        style.isGroupConversation = when (communication.conversationType) {
            CommunicationNotificationConversationType.ONE_TO_ONE_CHAT -> false
            else -> true
        }

        val isThread = communication.notificationType is ReplyPostCommunicationNotificationType
        style.conversationTitle = if (isThread) {
            context.getString(
                R.string.conversation_title_conversation_thread,
                communication.courseTitle,
                communication.containerTitle
            )
        } else {
            context.getString(
                R.string.conversation_title_conversation,
                communication.courseTitle,
                communication.containerTitle
            )
        }

        return@runBlocking style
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
        parentId: Long
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        parentId.asRequestCode(),
        buildIntentWithParentId<DeleteNotificationReceiver>(parentId),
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

        val resultIntent = buildIntentWithParentId<ReplyReceiver>(communication.parentId)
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
        val resultIntent = buildIntentWithParentId<MarkAsReadReceiver>(parentId)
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
        val resultIntent = buildIntentWithParentId<MuteConversationReceiver>(parentId)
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

    private inline fun <reified T: BaseCommunicationNotificationReceiver>buildIntentWithParentId(
        parentId: Long
    ) = Intent(context, T::class.java)
        .putExtra(BaseCommunicationNotificationReceiver.PARENT_ID, parentId)

    private fun Long.asRequestCode() = (this % Int.MAX_VALUE).toInt()
}

