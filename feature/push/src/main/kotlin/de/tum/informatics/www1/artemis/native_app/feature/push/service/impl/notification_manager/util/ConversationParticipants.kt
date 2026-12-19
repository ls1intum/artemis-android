package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import android.util.Log
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import coil3.toBitmap
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationMessageEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationNotificationConversationType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "ConversationParticipants"

/**
 * The people of a notification: the distinct senders of the shown messages without the app user, each with their
 * avatar. The key of each person is the author id of their messages.
 * @property icon the avatar of the other person of a one-to-one chat, else the initials of the other person or of the
 * conversation, else the icon of the app.
 */
internal data class ConversationParticipants(
    val people: List<Person>,
    val icon: IconCompat
) {

    /**
     * The sender of the message, null for a message of the app user.
     */
    fun senderOf(message: CommunicationMessageEntity): Person? =
        people.firstOrNull { person -> person.key == message.authorId }

    companion object {

        /**
         * Loads every avatar once, from the latest message of each sender, so that all messages of a sender show the
         * same, current avatar.
         * @param userId the author id of the app user, null if unknown, then every message has a sender.
         * @param conversationName the name of the conversation, for the initials of a conversation without avatar.
         * @param conversationId the id of the conversation, picks the color of its initials.
         */
        suspend fun load(
            context: Context,
            artemisImageProvider: ArtemisImageProvider,
            messages: List<CommunicationMessageEntity>,
            userId: String?,
            conversationType: CommunicationNotificationConversationType?,
            conversationName: String?,
            conversationId: Long
        ): ConversationParticipants {
            val latestOfSenders = messages
                .filter { message -> userId == null || message.authorId != userId }
                .asReversed()
                .distinctBy { message -> message.authorId }
                .asReversed()

            val people = latestOfSenders.map { message ->
                val icon = withContext(Dispatchers.IO) {
                    loadIcon(context, artemisImageProvider, message)
                }
                Person.Builder()
                    .setKey(message.authorId)
                    .setIcon(icon)
                    .setName(message.authorName)
                    .build()
            }

            val otherPerson = people.singleOrNull()
                ?.takeIf { conversationType == CommunicationNotificationConversationType.ONE_TO_ONE_CHAT }
            val icon = otherPerson?.icon
                ?: initialsIcon(otherPerson, conversationName, conversationId)
                ?: IconCompat.createWithResource(context, R.drawable.push_notification_icon)
            return ConversationParticipants(people, icon)
        }

        /**
         * The initials and the color of the placeholder that the app shows for the other person of a one-to-one chat,
         * else the initials of the conversation in a color of its own. A one-to-one chat whose shown messages are all
         * from the app user has no other person, it takes the initials of its name, the other person, in the color of
         * the conversation.
         */
        private fun initialsIcon(otherPerson: Person?, conversationName: String?, conversationId: Long): IconCompat? {
            val id = otherPerson?.key?.toLongOrNull()
            val name = otherPerson?.name?.toString()
            if (id != null && name != null) {
                InitialsIcon.create(id, name)?.let { icon -> return icon }
            }
            return conversationName?.let { name -> InitialsIcon.create(conversationId, name) }
        }

        private suspend fun loadIcon(
            context: Context,
            artemisImageProvider: ArtemisImageProvider,
            message: CommunicationMessageEntity
        ): IconCompat? {
            val result = artemisImageProvider.loadArtemisImage(
                context = context,
                imagePath = message.authorImageUrl ?: return null
            )

            return when (result) {
                is SuccessResult -> {
                    val bitmap = result.image.toBitmap()
                    IconCompat.createWithBitmap(bitmap.toCircleShape())
                }

                is ErrorResult -> {
                    Log.e(TAG, "Error while loading notification profile image: ${result.throwable}")
                    null
                }
            }
        }
    }
}
