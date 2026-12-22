package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.ProfilePictureData

/**
 * The drawn icons of conversations: the initials of a person without a profile picture in white on a colored circle,
 * with the initials and the color of the profile picture placeholder of the app, and the symbols of a conversation.
 */
internal object InitialsIcon {

    const val SIZE_PX = 192

    private const val TEXT_SIZE_RATIO = 0.4f

    private const val DRAWABLE_INSET_RATIO = 0.22f

    /**
     * @param seed the id that picks the color, the user id of a person or the id of a conversation.
     * @return null if the name is blank.
     */
    fun create(seed: Long, name: String): IconCompat? {
        val placeholder = ProfilePictureData.create(userId = seed, username = name, imageUrl = null)
            as? ProfilePictureData.InitialsPlaceholder ?: return null

        return text(placeholder.initials, placeholder.backgroundColor.toArgb(), TEXT_SIZE_RATIO)
    }

    /**
     * A text in white on a circle of the given color.
     * @param textSizeRatio the size of the text relative to the size of the icon.
     */
    fun text(text: String, @ColorInt color: Int, textSizeRatio: Float): IconCompat = circle(color) { canvas, radius ->
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        textPaint.color = Color.WHITE
        textPaint.textSize = SIZE_PX * textSizeRatio
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = Typeface.DEFAULT_BOLD
        val baseline = radius - (textPaint.descent() + textPaint.ascent()) / 2
        canvas.drawText(text, radius, baseline, textPaint)
    }

    /**
     * A drawable tinted white on a circle of the given color.
     */
    fun drawable(context: Context, @DrawableRes resId: Int, @ColorInt color: Int): IconCompat = circle(color) { canvas, _ ->
        val drawable = checkNotNull(ContextCompat.getDrawable(context, resId)).mutate()
        drawable.setTint(Color.WHITE)
        val inset = (SIZE_PX * DRAWABLE_INSET_RATIO).toInt()
        drawable.setBounds(inset, inset, SIZE_PX - inset, SIZE_PX - inset)
        drawable.draw(canvas)
    }

    private fun circle(@ColorInt color: Int, drawContent: (canvas: Canvas, radius: Float) -> Unit): IconCompat {
        val bitmap = createBitmap(SIZE_PX, SIZE_PX)
        val canvas = Canvas(bitmap)
        val radius = SIZE_PX / 2f

        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        circlePaint.color = color
        canvas.drawCircle(radius, radius, radius, circlePaint)
        drawContent(canvas, radius)

        return IconCompat.createWithBitmap(bitmap)
    }
}
