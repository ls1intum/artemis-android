package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.ProfilePictureData

/**
 * The icon of a conversation without a profile picture: its initials in white on a colored circle, with the initials
 * and the color of the profile picture placeholder of the app.
 */
internal object InitialsIcon {

    const val SIZE_PX = 192

    private const val TEXT_SIZE_RATIO = 0.4f

    /**
     * @param seed the id that picks the color, the user id of a person or the id of a conversation.
     * @return null if the name is blank.
     */
    fun create(seed: Long, name: String): IconCompat? {
        val placeholder = ProfilePictureData.create(userId = seed, username = name, imageUrl = null)
            as? ProfilePictureData.InitialsPlaceholder ?: return null

        val bitmap = createBitmap(SIZE_PX, SIZE_PX)
        val canvas = Canvas(bitmap)
        val radius = SIZE_PX / 2f

        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        circlePaint.color = placeholder.backgroundColor.toArgb()
        canvas.drawCircle(radius, radius, radius, circlePaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        textPaint.color = Color.WHITE
        textPaint.textSize = SIZE_PX * TEXT_SIZE_RATIO
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = Typeface.DEFAULT_BOLD
        val baseline = radius - (textPaint.descent() + textPaint.ascent()) / 2
        canvas.drawText(placeholder.initials, radius, baseline, textPaint)

        return IconCompat.createWithBitmap(bitmap)
    }
}
