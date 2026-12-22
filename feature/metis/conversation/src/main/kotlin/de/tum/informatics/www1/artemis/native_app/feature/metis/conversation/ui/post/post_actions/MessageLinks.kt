package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions

import android.text.SpannableString
import android.text.style.URLSpan
import android.text.util.Linkify
import androidx.core.net.toUri
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.ShareTextArtemisMarkdownTransformer
import org.commonmark.node.Code
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.Text
import org.commonmark.parser.Parser

/**
 * Finds the links of a message that the user can tap in the rendered message, to offer them in the message menu.
 * External links are found as rendering finds them: the inline links and autolinks of the markdown, plus the web
 * urls that Linkify finds in the remaining text. Code is skipped, and only http and https links are listed.
 * Exercise, lecture, FAQ and channel references contribute the web links of [ShareTextArtemisMarkdownTransformer].
 * Uploaded files and lecture attachments are not listed.
 */
internal object MessageLinks {

    const val MAX_LINKS = 5

    private val parser: Parser = Parser.builder().build()

    /**
     * A found link, with the text by which its position in the share text is found.
     */
    private class FoundLink(val url: String, val searchText: String)

    fun find(markdown: String, serverUrl: String, courseId: Long): List<String> {
        val transformer = ShareTextArtemisMarkdownTransformer(serverUrl, courseId)
        val shareText = transformer.toShareText(markdown)
        val referenceLinks = transformer.referenceWebUrls.map { url -> FoundLink(url, url) }
        val externalLinks = mutableListOf<FoundLink>()
        collectExternalLinks(parser.parse(markdown), externalLinks)

        return (referenceLinks + externalLinks)
            .filter { link -> isWebUrl(link.url) }
            .sortedBy { link -> shareText.indexOf(link.searchText).takeIf { it >= 0 } ?: Int.MAX_VALUE }
            .map { link -> link.url }
            .distinct()
            .take(MAX_LINKS)
    }

    /**
     * The url as host and path, to show it in little space.
     */
    fun shorten(url: String): String {
        val uri = url.toUri()
        return (uri.host.orEmpty() + uri.path.orEmpty()).ifEmpty { url }
    }

    private fun collectExternalLinks(node: Node, links: MutableList<FoundLink>) {
        when (node) {
            is Link -> {
                links += FoundLink(node.destination, node.destination)
                return
            }

            is Code, is FencedCodeBlock, is IndentedCodeBlock, is HtmlBlock, is HtmlInline, is Image -> return

            is Text -> {
                links += linkify(node.literal)
                return
            }
        }

        var child = node.firstChild
        while (child != null) {
            collectExternalLinks(child, links)
            child = child.next
        }
    }

    private fun linkify(text: String): List<FoundLink> {
        val spannable = SpannableString(text)
        if (!Linkify.addLinks(spannable, Linkify.WEB_URLS)) return emptyList()

        return spannable.getSpans(0, spannable.length, URLSpan::class.java)
            .sortedBy { span -> spannable.getSpanStart(span) }
            .map { span ->
                FoundLink(
                    url = span.url,
                    searchText = text.substring(spannable.getSpanStart(span), spannable.getSpanEnd(span))
                )
            }
    }

    private fun isWebUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
}
