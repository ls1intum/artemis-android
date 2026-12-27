package de.tum.informatics.www1.artemis.native_app.feature.iris.citation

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
 * The text of an answer, split at the sources it names. A marker in code or in a link is part of the text.
 */
class IrisCitedText private constructor(private val parts: List<Part>) {

    private sealed interface Part {
        data class Text(val markdown: String) : Part

        data class Source(val citation: IrisCitation) : Part
    }

    /** Sources that follow each other in a line are shown as one. */
    val groups: List<List<IrisCitation>>

    private val partsWithGroups: List<Any>

    init {
        val result = mutableListOf<Any>()
        var space: Part.Text? = null
        parts.forEach { part ->
            val group = result.lastOrNull() as? Group
            when {
                part is Part.Source && group != null -> {
                    space = null
                    group.citations += part.citation
                }

                part is Part.Source -> result += Group(mutableListOf(part.citation))

                // Belongs to the group if another source follows.
                group != null && space == null && (part as Part.Text).isSpaceInLine -> space = part

                else -> {
                    space?.let(result::add)
                    space = null
                    result += part
                }
            }
        }
        space?.let(result::add)
        partsWithGroups = result
        groups = result.filterIsInstance<Group>().map { it.citations }
    }

    private class Group(val citations: MutableList<IrisCitation>)

    private val Part.Text.isSpaceInLine: Boolean
        get() = markdown.all { it.isWhitespace() && it != '\n' && it != '\r' }

    /**
     * @param link the title and the address of the link that stands for a group.
     */
    fun toMarkdown(link: (index: Int, group: List<IrisCitation>) -> Pair<String, String>): String {
        var index = 0
        val markdown = StringBuilder()
        partsWithGroups.forEach { part ->
            when (part) {
                is Group -> {
                    val (title, url) = link(index++, part.citations)
                    // An exclamation mark right before a link makes it an image.
                    if (markdown.endsWith('!') && !markdown.isEscaped(markdown.lastIndex)) {
                        markdown.insert(markdown.lastIndex, '\\')
                    }
                    markdown.append("[${title.replace(PUNCTUATION) { "\\${it.value}" }}]($url)")
                }

                is Part.Text -> markdown.append(part.markdown)
            }
        }
        return markdown.toString()
    }

    /** For copying and sharing. */
    fun withoutSources(): String = parts.filterIsInstance<Part.Text>().joinToString("") { it.markdown }.trim()

    companion object {
        private val PUNCTUATION = Regex("""[!-/:-@\[-`{-~]""")
        private val PLACEHOLDER = Regex("\uE000([0-9]+)\uE001")
        private val parser = Parser.builder().build()

        fun parse(source: String): IrisCitedText {
            val markers = IrisCitation.MARKER.findAll(source).filterNot { source.isEscaped(it.range.first) }.toList()
            if (markers.isEmpty()) return IrisCitedText(listOf(Part.Text(source)))

            val literalMarkers = source.literalMarkers(markers)
            val parts = mutableListOf<Part>()
            var start = 0
            markers.forEachIndexed { index, marker ->
                if (index in literalMarkers) return@forEachIndexed
                if (marker.range.first > start) parts += Part.Text(source.substring(start, marker.range.first))
                parts += Part.Source(IrisCitation.of(marker))
                start = marker.range.last + 1
            }
            if (start < source.length) parts += Part.Text(source.substring(start))
            return IrisCitedText(parts)
        }

        private fun CharSequence.isEscaped(index: Int): Boolean =
            substring(0, index).takeLastWhile { it == '\\' }.length % 2 == 1

        /**
         * Lets the parser decide what is code or a link: it gets the text with a placeholder for every marker.
         */
        private fun String.literalMarkers(markers: List<MatchResult>): Set<Int> {
            val text = StringBuilder(this)
            markers.withIndex().reversed().forEach { (index, marker) ->
                text.replace(marker.range.first, marker.range.last + 1, "\uE000$index\uE001")
            }
            val literal = mutableSetOf<Int>()
            fun find(content: String?) = PLACEHOLDER.findAll(content.orEmpty()).mapNotNullTo(literal) { it.groupValues[1].toIntOrNull() }

            parser.parse(text.toString()).accept(object : AbstractVisitor() {
                private var linkDepth = 0

                override fun visit(code: Code) {
                    find(code.literal)
                }

                override fun visit(codeBlock: FencedCodeBlock) {
                    find(codeBlock.info)
                    find(codeBlock.literal)
                }

                override fun visit(codeBlock: IndentedCodeBlock) {
                    find(codeBlock.literal)
                }

                override fun visit(html: HtmlBlock) {
                    find(html.literal)
                }

                override fun visit(html: HtmlInline) {
                    find(html.literal)
                }

                override fun visit(link: Link) {
                    find(link.destination)
                    find(link.title)
                    visitLink(link)
                }

                override fun visit(image: Image) {
                    find(image.destination)
                    find(image.title)
                    visitLink(image)
                }

                override fun visit(text: Text) {
                    if (linkDepth > 0) find(text.literal)
                }

                private fun visitLink(node: Node) {
                    linkDepth++
                    visitChildren(node)
                    linkDepth--
                }
            })
            return literal
        }
    }
}
