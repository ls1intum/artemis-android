package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions

import android.text.SpannableString
import android.text.style.URLSpan
import android.text.util.Linkify
import androidx.core.net.toUri
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ArtemisDeeplink
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ArtemisWebLinks
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.PostArtemisMarkdownTransformer
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.ShareTextArtemisMarkdownTransformer
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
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
 * Links are found in what rendering parses, the markdown after [PostArtemisMarkdownTransformer]: its inline links and
 * autolinks, the `<a href>` links of its HTML, plus the web urls that Linkify finds in the remaining text. Code is
 * skipped, and only http and https links are listed. The in-app links of exercise, lecture, FAQ and channel
 * references are listed as the web links of [ShareTextArtemisMarkdownTransformer]. Uploaded files and lecture
 * attachments are not listed.
 */
internal object MessageLinks {

    const val MAX_LINKS = 5

    // Configured like Markwon in MarkdownRenderFactory, so that the same nodes are found
    private val parser: Parser = Parser.builder()
        .extensions(listOf(StrikethroughExtension.create(), TablesExtension.create()))
        .build()

    private val htmlLinkPattern = "<a\\s[^>]*?\\bhref\\s*=\\s*([\"'])(.*?)\\1".toRegex(RegexOption.IGNORE_CASE)

    fun find(markdown: String, serverUrl: String, courseId: Long): List<String> {
        val shareTransformer = ShareTextArtemisMarkdownTransformer(serverUrl, courseId)
        shareTransformer.toShareText(markdown)
        val referenceWebUrls = shareTransformer.referenceWebUrls
        val strippedServerUrl = serverUrl.trimEnd('/')
        val renderedMarkdown = PostArtemisMarkdownTransformer(strippedServerUrl, courseId).transformMarkdown(markdown)

        val links = mutableListOf<String>()
        collectLinks(parser.parse(renderedMarkdown), links)

        return links
            .mapNotNull { url ->
                if (url.startsWith(ArtemisDeeplink.IN_APP_HOST)) {
                    referenceWebUrl(url, serverUrl, courseId).takeIf { it in referenceWebUrls }
                } else {
                    url.takeIf { isWebUrl(it) && !isUploadedFile(it, strippedServerUrl) }
                }
            }
            // A reference whose in-app link was not found keeps its place after the links in source order
            .plus(referenceWebUrls)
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

    private fun collectLinks(node: Node, links: MutableList<String>) {
        when (node) {
            is Link -> {
                links += node.destination
                return
            }

            is HtmlInline -> {
                links += htmlLinks(node.literal)
                return
            }

            is HtmlBlock -> {
                links += htmlLinks(node.literal)
                return
            }

            is Code, is FencedCodeBlock, is IndentedCodeBlock, is Image -> return

            is Text -> {
                links += linkify(node.literal)
                return
            }
        }

        var child = node.firstChild
        while (child != null) {
            collectLinks(child, links)
            child = child.next
        }
    }

    private fun htmlLinks(html: String): List<String> =
        htmlLinkPattern.findAll(html).map { matchResult -> matchResult.groupValues[2] }.toList()

    private fun linkify(text: String): List<String> {
        val spannable = SpannableString(text)
        if (!Linkify.addLinks(spannable, Linkify.WEB_URLS)) return emptyList()

        return spannable.getSpans(0, spannable.length, URLSpan::class.java)
            .sortedBy { span -> spannable.getSpanStart(span) }
            .map { span -> span.url }
    }

    /**
     * The web link of an in-app link that [PostArtemisMarkdownTransformer] made of a reference.
     */
    private fun referenceWebUrl(inAppLink: String, serverUrl: String, courseId: Long): String {
        val path = inAppLink.removePrefix(ArtemisDeeplink.IN_APP_HOST)
        val conversationId = path.substringAfter("/messages?conversationId=", missingDelimiterValue = "").toLongOrNull()
        return if (conversationId != null) {
            ArtemisWebLinks.conversation(serverUrl, courseId, conversationId)
        } else {
            ArtemisWebLinks.relativePath(serverUrl, path)
        }
    }

    // Uploaded files are linked to the server's file endpoints, as in ArtemisMarkdownTransformer
    private fun isUploadedFile(url: String, strippedServerUrl: String): Boolean =
        url.startsWith("$strippedServerUrl/api/files/") || url.startsWith("$strippedServerUrl/api/core/files/")

    private fun isWebUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
}
