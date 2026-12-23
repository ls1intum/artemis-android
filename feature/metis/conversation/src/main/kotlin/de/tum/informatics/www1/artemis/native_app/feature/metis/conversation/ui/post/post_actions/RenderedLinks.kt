package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions

import android.text.SpannableString
import android.text.style.URLSpan
import android.text.util.Linkify
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.AbstractVisitor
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
 * A link or an image of rendered markdown.
 *
 * @property label the text of the link or the description of the image, empty if there is none.
 */
internal data class RenderedLink(
    val url: String,
    val label: String,
    val isImage: Boolean
)

/**
 * Finds the links and images in the markdown that is rendered: markdown links and images, autolinks, the `<a href>`
 * and `<img src>` of its HTML, plus the web urls that Linkify finds in the remaining text. Code is skipped.
 */
internal object RenderedLinks {

    // Configured like Markwon in MarkdownRenderFactory, so that the same nodes are found
    private val parser: Parser = Parser.builder()
        .extensions(listOf(StrikethroughExtension.create(), TablesExtension.create()))
        .build()

    // Groups: 1 is set for an image, 3 is the url and 4 the content up to the end tag of a link, if both are in one block.
    // The content is only looked at, so that an image in it is found as well.
    private val htmlLinkPattern =
        "<(?:a\\s[^>]*?\\bhref|(img)\\s[^>]*?\\bsrc)\\s*=\\s*([\"'])(.*?)\\2[^>]*>(?:(?=([\\s\\S]*?)</a))?"
            .toRegex(RegexOption.IGNORE_CASE)

    private val htmlTagPattern = "<[^>]*>".toRegex()

    private val htmlDescriptionPattern = "\\balt\\s*=\\s*([\"'])(.*?)\\1".toRegex(RegexOption.IGNORE_CASE)

    /** All links and images in order of appearance. */
    fun find(renderedMarkdown: String): List<RenderedLink> {
        val links = mutableListOf<RenderedLink>()
        collect(parser.parse(renderedMarkdown), isInLink = false, links)
        return links
    }

    private fun collect(node: Node, isInLink: Boolean, links: MutableList<RenderedLink>) {
        when (node) {
            is Link -> links += RenderedLink(node.destination, textOf(node), isImage = false)

            is Image -> {
                links += RenderedLink(node.destination, textOf(node), isImage = true)
                return
            }

            is HtmlInline -> links += htmlLinks(node.literal, inlineText = { textUpToEndTag(node) })
                .filter { it.isImage || !isInLink }

            is HtmlBlock -> links += htmlLinks(node.literal)

            is Code, is FencedCodeBlock, is IndentedCodeBlock -> return

            // The text of a link leads to the link, not to a url in it
            is Text -> if (!isInLink) links += linkify(node.literal)
        }

        var child = node.firstChild
        while (child != null) {
            collect(child, isInLink || node is Link, links)
            child = child.next
        }
    }

    private fun textOf(node: Node): String {
        val text = StringBuilder()
        node.accept(
            object : AbstractVisitor() {
                override fun visit(node: Text) {
                    text.append(node.literal)
                }

                override fun visit(node: Code) {
                    text.append(node.literal)
                }
            }
        )
        return text.toString()
    }

    /** @param inlineText the text of a link whose end tag is another node. */
    private fun htmlLinks(html: String, inlineText: () -> String = { "" }): List<RenderedLink> =
        htmlLinkPattern.findAll(html)
            .map { matchResult ->
                val isImage = matchResult.groups[1] != null
                val label = if (isImage) {
                    htmlDescriptionPattern.find(matchResult.value)?.groupValues?.get(2).orEmpty()
                } else {
                    matchResult.groups[4]?.value?.replace(htmlTagPattern, "") ?: inlineText()
                }
                RenderedLink(matchResult.groupValues[3], label.trim(), isImage)
            }
            .toList()

    private fun textUpToEndTag(startTag: HtmlInline): String =
        generateSequence(startTag.next) { it.next }
            .takeWhile { it !is HtmlInline || !it.literal.startsWith("</a", ignoreCase = true) }
            .joinToString(separator = "") { if (it is Text) it.literal else textOf(it) }

    private fun linkify(text: String): List<RenderedLink> {
        val spannable = SpannableString(text)
        if (!Linkify.addLinks(spannable, Linkify.WEB_URLS)) return emptyList()

        return spannable.getSpans(0, spannable.length, URLSpan::class.java)
            .sortedBy { span -> spannable.getSpanStart(span) }
            .map { span -> RenderedLink(span.url, label = "", isImage = false) }
    }
}
