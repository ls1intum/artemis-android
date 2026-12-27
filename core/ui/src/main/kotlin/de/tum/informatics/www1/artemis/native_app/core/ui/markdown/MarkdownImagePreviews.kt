package de.tum.informatics.www1.artemis.native_app.core.ui.markdown

import android.text.Spannable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.view.View
import androidx.compose.runtime.compositionLocalOf
import io.noties.markwon.image.AsyncDrawableSpan

/**
 * Whether tapping an image in a [MarkdownText] opens the full screen image viewer, like `imagePreviewsEnabled` on iOS.
 * Off by default; the thread view enables it, while a tap on an image in the conversation still opens the thread.
 */
val LocalMarkdownImagePreviewsEnabled = compositionLocalOf { false }

/**
 * Opens the image viewer for [url] when the image is tapped; [description] is the image's alt text.
 */
internal class MarkdownImageClickSpan(
    val url: String,
    val description: String,
    private val onImageClick: (MarkdownImageClickSpan) -> Unit,
) : ClickableSpan() {

    override fun onClick(widget: View) {
        // Like in BaseMarkdownLinkResolver: keeps the click on the text view (e.g. opening the thread) from firing.
        widget.cancelPendingInputEvents()
        widget.isPressed = false
        onImageClick(this)
    }

    override fun updateDrawState(ds: TextPaint) {
        // The image is drawn by its AsyncDrawableSpan; the alt text below must not get link styling.
    }
}

/**
 * Adds a [MarkdownImageClickSpan] to every web image in [spanned]. An image that already lies in a link keeps
 * opening that link, and app resource images (such as the link type icons) are left alone.
 */
internal fun addImageClickSpans(
    spanned: Spanned,
    onImageClick: (MarkdownImageClickSpan) -> Unit,
): Spanned {
    val imageSpans = spanned.getSpans(0, spanned.length, AsyncDrawableSpan::class.java)
    if (imageSpans.isEmpty()) return spanned

    val spannable: Spannable = spanned as? Spannable ?: SpannableString(spanned)
    for (imageSpan in imageSpans) {
        val url = imageSpan.drawable.destination
        if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) continue

        val start = spannable.getSpanStart(imageSpan)
        val end = spannable.getSpanEnd(imageSpan)
        if (spannable.getSpans(start, end, ClickableSpan::class.java).isNotEmpty()) continue

        spannable.setSpan(
            MarkdownImageClickSpan(url, spannable.subSequence(start, end).toString(), onImageClick),
            start,
            end,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }
    return spannable
}
