package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import java.text.DateFormat
import kotlin.time.Instant

/**
 * The custom views of a message notification. The collapsed view shows only the message next to the sender's image,
 * the expanded view adds sender, time and conversation. A custom expanded view hides the system actions, so it shows
 * the actions itself.
 */
internal object CommunicationNotificationViews {

    /**
     * The size of the badged image in pixels, the views show it at 40dp and 44dp.
     */
    private const val IMAGE_SIZE = 96

    /**
     * What the views of one notification show: the shown message, its sender's image and the targets of the actions.
     * A null action is not offered, all of them are null if the notification offers no actions.
     */
    data class Content(
        val sender: String,
        val date: Instant,
        val conversation: String,
        val text: CharSequence,
        val image: Bitmap,
        val reply: PendingIntent?,
        val markAsRead: PendingIntent?,
        val mute: PendingIntent?,
        val save: PendingIntent?
    )

    fun collapsed(context: Context, content: Content): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.push_notification_collapsed)
        views.setTextViewText(R.id.push_notification_text, content.text)
        views.setImageViewBitmap(R.id.push_notification_image, content.image)
        views.setContentDescription(R.id.push_notification_text, description(content))
        return views
    }

    fun expanded(context: Context, content: Content): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.push_notification_expanded)
        views.setTextViewText(R.id.push_notification_sender, content.sender)
        views.setTextViewText(R.id.push_notification_time, formatTime(content.date))
        views.setTextViewText(R.id.push_notification_conversation, content.conversation)
        views.setTextViewText(R.id.push_notification_text, content.text)
        views.setImageViewBitmap(R.id.push_notification_image, content.image)
        views.setContentDescription(R.id.push_notification_content, description(content))

        bindAction(views, R.id.push_notification_action_reply, content.reply)
        bindAction(views, R.id.push_notification_action_mark_as_read, content.markAsRead)
        bindAction(views, R.id.push_notification_action_mute, content.mute)
        bindAction(views, R.id.push_notification_action_save, content.save)
        val hasActions = listOfNotNull(content.reply, content.markAsRead, content.mute, content.save).isNotEmpty()
        views.setViewVisibility(R.id.push_notification_actions, if (hasActions) View.VISIBLE else View.GONE)
        return views
    }

    /**
     * The sender's image with the app icon as a small badge at its bottom end, like the image of a conversation
     * notification. Without an image of the sender the app icon stands in, so that the notification always shows one.
     */
    fun badgedImage(context: Context, avatar: IconCompat?): Bitmap {
        val result = createBitmap(IMAGE_SIZE, IMAGE_SIZE)
        val canvas = Canvas(result)
        val appIcon = context.applicationInfo.loadIcon(context.packageManager)
        val avatarDrawable = avatar?.loadDrawable(context) ?: appIcon
        avatarDrawable.setBounds(0, 0, IMAGE_SIZE, IMAGE_SIZE)
        avatarDrawable.draw(canvas)

        val badgeSize = IMAGE_SIZE * 4 / 10
        val badgeStart = IMAGE_SIZE - badgeSize
        val badgeCenter = badgeStart + badgeSize / 2f
        val ring = Paint(Paint.ANTI_ALIAS_FLAG)
        ring.color = Color.WHITE
        canvas.drawCircle(badgeCenter, badgeCenter, badgeSize / 2f + 3f, ring)

        val badge = createBitmap(badgeSize, badgeSize)
        appIcon.setBounds(0, 0, badgeSize, badgeSize)
        appIcon.draw(Canvas(badge))
        canvas.drawBitmap(badge.toCircleShape(), badgeStart.toFloat(), badgeStart.toFloat(), null)
        return result
    }

    private fun bindAction(views: RemoteViews, viewId: Int, pendingIntent: PendingIntent?) {
        if (pendingIntent == null) {
            views.setViewVisibility(viewId, View.GONE)
        } else {
            views.setOnClickPendingIntent(viewId, pendingIntent)
        }
    }

    /**
     * The time of a message from today, otherwise its date.
     */
    private fun formatTime(date: Instant): String =
        DateUtils.formatSameDayTime(
            date.toEpochMilliseconds(),
            System.currentTimeMillis(),
            DateFormat.SHORT,
            DateFormat.SHORT
        ).toString()

    /**
     * Read by screen readers instead of the separate texts, the image carries no information of its own.
     */
    private fun description(content: Content): String =
        "${content.sender}, ${content.conversation}: ${content.text}"
}
